package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thormod.ThorMod;
import com.thormod.deadpool.Injury;
import com.thormod.deadpool.Injury.Parts;
import com.thormod.network.Net;
import com.thormod.registry.ModRegistry;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Missing and regrowing limbs, severed pieces, falling arrows and crawling. */
@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT)
public final class DeadpoolClient {
    public static final class State {
        public boolean powers;
        public Injury injury = Injury.NONE;
        private long start;
        private int total = 1;
        private int attackerId = -1;
        private float yaw, walk, walkOld, moving;
        private CameraType camera;

        /** Regeneration progress, which starts when the opening scene ends. */
        public float progress(float partial) {
            return Mth.clamp((age(partial) - injury.scene) / Math.max(1, total - injury.scene), 0, 1);
        }

        public boolean inScene() {
            return injury != Injury.NONE && ClientState.ticks - start < injury.scene;
        }

        public int secondsLeft() {
            return (int) Math.max(0, (start + total - ClientState.ticks + 19) / 20);
        }

        float age(float partial) {
            return ClientState.ticks - start + partial;
        }
    }

    /** A piece lying in the world. Purely visual. */
    private static final class Debris {
        int owner;
        int parts;          // a body part to draw, 0 for an arrow, -1 for a small chunk
        int color;
        Vec3 pos, old, velocity;
        float spin, oldSpin, spinSpeed, facing;
        int age, life, floatTicks;
        boolean grounded;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();
    private static final List<Debris> DEBRIS = new ArrayList<>();
    private static final ItemStack ARROW = new ItemStack(Items.ARROW);
    private static final int FLESH = 0xB81E28, VENOM = 0x6BBF3A, GOO = 0x8B4BC0, LAVA_COLOR = 0xFF7A18;

    public record Scene(Injury kind, State state) {
        float age(float partial) {
            return state.age(partial);
        }
    }

    /** The running scene this mob is acting in, or null. */
    public static Scene sceneFor(int mobId) {
        for (State s : STATES.values()) {
            if (s.attackerId == mobId && s.inScene()) return new Scene(s.injury, s);
        }
        return null;
    }

    private static int colorOf(Injury kind) {
        return kind == Injury.VENOM_LEG ? VENOM : kind == Injury.MELTED ? GOO : kind == Injury.LAVA ? LAVA_COLOR : FLESH;
    }

    public static State get(int id) {
        return STATES.computeIfAbsent(id, k -> new State());
    }

    private static Injury injuryOf(Player p) {
        State s = STATES.get(p.getId());
        return s == null ? Injury.NONE : s.injury;
    }

    // ---- messages ----

    public static void sync(Net.Deadpool msg) {
        State s = get(msg.entityId());
        Injury before = s.injury;
        s.powers = msg.powers();
        s.injury = Injury.byOrdinal(msg.injury());
        s.total = Math.max(1, msg.total());
        s.start = ClientState.ticks - (msg.total() - msg.left());

        Minecraft mc = Minecraft.getInstance();
        if (s.injury == Injury.NONE) restoreCamera(mc, s);
        if (mc.level == null || !(mc.level.getEntity(msg.entityId()) instanceof Player p)) return;
        if (before.crawls && !s.injury.crawls) p.setForcedPose(null);
        if (msg.fresh()) {
            s.attackerId = msg.attackerId();
            s.yaw = msg.yaw();
            s.walk = s.walkOld = s.moving = 0;
            DEBRIS.removeIf(d -> d.owner == msg.entityId() && d.parts > 0);
            if (p == mc.player && s.injury.scene > 20) { // watch it happen, from the side
                if (s.camera == null) s.camera = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        } else if (s.injury == Injury.NONE && before != Injury.NONE) {
            s.attackerId = -1;
            DEBRIS.removeIf(d -> d.owner == msg.entityId() && d.parts > 0);
            sound(p, SoundEvents.PLAYER_LEVELUP, 0.4F, 1.4F);
        }
    }

    private static void restoreCamera(Minecraft mc, State s) {
        if (s.camera != null) {
            mc.options.setCameraType(s.camera);
            s.camera = null;
        }
    }

    /** Sounds and bursts timed to the scene. */
    private static void beat(Player p, State s, int t) {
        ClientLevel level = (ClientLevel) p.level();
        Injury kind = s.injury;
        Vec3 mid = p.position().add(0, 1.0, 0);
        int pop = kind.pop;
        switch (kind) {
            case HALVED -> {
                if (t == 2) sound(p, SoundEvents.IRON_GOLEM_ATTACK, 1.6F, 0.6F);
                if (t > 26 && t < pop && t % 5 == 0) sound(p, SoundEvents.SLIME_SQUISH, 1.0F, 0.5F + t * 0.01F);
            }
            case ZOMBIE_BITE -> {
                if (t == 2) sound(p, SoundEvents.ZOMBIE_AMBIENT, 1.4F, 0.8F);
                if (t > 10 && t < pop && t % 7 == 0) {
                    sound(p, SoundEvents.GENERIC_EAT, 1.4F, 0.6F);
                    chunks(p, mid.add(Vec3.directionFromRotation(0, s.yaw).scale(0.6)).add(0, 0.3, 0), 5, FLESH);
                }
            }
            case HEADLESS -> {
                if (t == 2) sound(p, SoundEvents.ENDERMAN_SCREAM, 1.2F, 0.9F);
                if (t > 28 && t < pop && t % 5 == 0) sound(p, SoundEvents.SLIME_SQUISH, 0.9F, 0.7F);
            }
            case BOTH_ARMS -> {
                if (t == 2) sound(p, SoundEvents.PIGLIN_BRUTE_ANGRY, 1.3F, 0.9F);
                if (t > 8 && t < pop - 8 && t % 9 == 0) sound(p, SoundEvents.PLAYER_HURT_DROWN, 0.8F, 1.2F);
                if (t == pop - 4 || t == pop + 14) sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.7F);
            }
            case CHOPPED_ARM, WITHERED_SIDE -> {
                if (t == 2) sound(p, kind == Injury.CHOPPED_ARM ? SoundEvents.VINDICATOR_CELEBRATE
                        : SoundEvents.WITHER_SKELETON_AMBIENT, 1.2F, 0.8F);
                if (t == pop - 4) sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.6F);
            }
            case VENOM_LEG -> {
                if (t == 2) sound(p, SoundEvents.SPIDER_AMBIENT, 1.4F, 0.8F);
                if (t > 14 && t % 8 == 0) chunks(p, p.position().add(0, 0.4, 0), 4, VENOM);
            }
            case SHOT_LEG -> {
                if (t == 4) sound(p, SoundEvents.SKELETON_AMBIENT, 1.2F, 0.8F);
                if (t == pop - 4) sound(p, SoundEvents.ARROW_SHOOT, 1.6F, 0.7F);
                if (t == pop) {
                    sound(p, SoundEvents.ARROW_HIT, 1.6F, 0.7F);
                    piece(p, 0, 0.6, new Vec3(0, 0.15, 0), 30, 0);
                }
            }
            case MELTED, LAVA -> {
                if (t % 6 == 0) {
                    sound(p, kind == Injury.LAVA ? SoundEvents.LAVA_POP : SoundEvents.BREWING_STAND_BREW, 1.2F, 0.7F);
                    chunks(p, p.position().add(0, 0.3, 0), 3, colorOf(kind));
                }
            }
            case BROKEN_LEGS -> {
                if (t == 1) {
                    sound(p, SoundEvents.BONE_BLOCK_BREAK, 1.6F, 0.7F);
                    sound(p, SoundEvents.TURTLE_EGG_CRACK, 1.6F, 0.6F);
                    burst(level, ParticleTypes.POOF, p.position(), 16, 0.5, 0.06);
                }
            }
            case BLOWN_APART -> {
                if (t == pop) {
                    sound(p, SoundEvents.GENERIC_EXPLODE, 0.8F, 1.5F);
                    burst(level, ParticleTypes.LARGE_SMOKE, mid, 20, 0.5, 0.08);
                }
            }
            case FLATTENED -> {
                if (t == 2) sound(p, SoundEvents.RAVAGER_ROAR, 1.3F, 1.0F);
                if (t == 18) {
                    sound(p, SoundEvents.SLIME_SQUISH, 2.0F, 0.5F);
                    burst(level, ParticleTypes.CLOUD, p.position().add(0, 0.1, 0), 40, 0.7, 0.12);
                }
            }
            case BURNED -> {
                if (t % 4 == 0) burst(level, ParticleTypes.FLAME, mid, 8, 0.6, 0.02);
                if (t == 2) sound(p, SoundEvents.PLAYER_HURT_ON_FIRE, 1.2F, 0.9F);
            }
            case DROWNED, SUFFOCATED -> {
                if (t % 8 == 0) {
                    sound(p, SoundEvents.PLAYER_HURT_DROWN, 1.0F, 0.9F);
                    burst(level, ParticleTypes.BUBBLE_POP, mid.add(0, 0.6, 0), 6, 0.3, 0.03);
                }
            }
            case FROZEN -> {
                if (t % 6 == 0) burst(level, ParticleTypes.SNOWFLAKE, mid, 8, 0.6, 0.01);
                if (t == 30) sound(p, SoundEvents.GLASS_PLACE, 1.2F, 0.7F);
            }
            case SHOCKED -> {
                if (t % 3 == 0) burst(level, ModRegistry.SPARK.get(), mid, 8, 0.6, 0.1);
                if (t == 1) sound(p, ModRegistry.STRIKE.get(), 1.2F, 1.2F);
            }
            default -> {
                if (t == 2) sound(p, SoundEvents.PLAYER_ATTACK_CRIT, 1.4F, 0.6F);
            }
        }
        // the moment each part comes free
        for (int part : new int[]{Parts.HEAD, Parts.RIGHT_ARM, Parts.LEFT_ARM, Parts.RIGHT_LEG, Parts.LEFT_LEG}) {
            if (!kind.lost(part) || t != Math.max(1, kind.popTick(part))) continue;
            sound(p, SoundEvents.BONE_BLOCK_BREAK, 1.6F, 0.6F);
            sound(p, SoundEvents.SLIME_SQUISH, 1.6F, 0.8F);
            float[] at = Rig.attachment(Poses.get(kind, t, 0, 0, 0), s.yaw, part);
            chunks(p, p.position().add(at[0], at[1], at[2]), 18, colorOf(kind));
            if (kind != Injury.MELTED && kind != Injury.LAVA) {
                float[] off = pullOffset(kind, part, 1, s.yaw);
                RandomSource r = level.random;
                Vec3 velocity = kind == Injury.BLOWN_APART
                        ? new Vec3(r.nextGaussian() * 0.25, 0.4 + r.nextDouble() * 0.3, r.nextGaussian() * 0.25)
                        : new Vec3(off[0] * 0.2, 0.15 + off[1] * 0.1, off[2] * 0.2);
                piece(p, part, at[1] + off[1], velocity, 25, 0);
                Debris d = DEBRIS.get(DEBRIS.size() - 1);
                d.pos = d.old = d.pos.add(at[0] + off[0], 0, at[2] + off[2]);
            }
        }
    }

    /** How far, and which way, a part has been drawn from the body. */
    private static float[] pullOffset(Injury kind, int part, float pull, float yaw) {
        Vec3 f = Vec3.directionFromRotation(0, yaw);              // toward the attacker
        Vec3 r = Vec3.directionFromRotation(0, yaw + 90);         // the player's right
        double side = part == Parts.LEFT_ARM || part == Parts.LEFT_LEG ? -1 : 1;
        Vec3 v = switch (kind) {
            case HALVED -> new Vec3(0, -0.85, 0);
            case HEADLESS -> new Vec3(0, 0.8, 0).add(f.scale(0.1));
            case ZOMBIE_BITE -> f.scale(0.75).add(0, 0.05, 0);
            case VENOM_LEG -> f.scale(0.75);
            case SHOT_LEG -> f.scale(-0.8);
            case MELTED, LAVA -> new Vec3(0, -0.4, 0).add(r.scale(side * 0.15));
            case BOTH_ARMS, CHOPPED_ARM, WITHERED_SIDE -> r.scale(side * 0.6).add(0, -0.15, 0);
            default -> Vec3.ZERO;
        };
        return new float[]{(float) v.x * pull, (float) v.y * pull, (float) v.z * pull};
    }

    private static void chunks(Player p, Vec3 at, int count, int color) {
        RandomSource r = p.level().random;
        int n = (int) Math.ceil(count * com.thormod.config.ThorConfig.PARTICLE_DENSITY.get());
        for (int i = 0; i < n; i++) {
            if (DEBRIS.size() >= 220) DEBRIS.remove(0);
            Debris d = new Debris();
            d.owner = p.getId();
            d.parts = -1;
            d.color = color;
            d.pos = d.old = at;
            d.velocity = new Vec3(r.nextGaussian() * 0.12, 0.08 + r.nextDouble() * 0.2, r.nextGaussian() * 0.12);
            d.life = 40 + r.nextInt(50);
            d.facing = r.nextFloat() * 360;
            d.spinSpeed = 20;
            DEBRIS.add(d);
        }
    }

    public static void arrowOut(int entityId) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(entityId) instanceof Player p)) return;
        RandomSource r = level.random;
        piece(p, 0, 0.6 + r.nextDouble() * 0.8,
                new Vec3(r.nextGaussian() * 0.12, 0.12, r.nextGaussian() * 0.12), 25, 0);
        sound(p, SoundEvents.ITEM_PICKUP, 0.5F, 0.6F);
        chunks(p, p.position().add(0, 1, 0), 3, FLESH);
    }

    private static void piece(Player p, int parts, double height, Vec3 velocity, float spin, int floatTicks) {
        if (DEBRIS.size() >= 220) DEBRIS.remove(0);
        Debris d = new Debris();
        d.owner = p.getId();
        d.parts = parts;
        d.pos = d.old = p.position().add(0, height, 0);
        d.velocity = velocity;
        d.spinSpeed = spin;
        d.facing = p.yBodyRot;
        d.floatTicks = floatTicks;
        d.life = parts == 0 ? 60 : get(p.getId()).total;
        DEBRIS.add(d);
    }

    private static void sound(Player p, SoundEvent sound, float volume, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        float v = volume * com.thormod.config.ThorConfig.SOUND_VOLUME.get().floatValue();
        if (v > 0) mc.level.playLocalSound(p.getX(), p.getY(), p.getZ(), sound, SoundSource.PLAYERS, v, pitch, false);
    }

    private static void burst(ClientLevel level, ParticleOptions type, Vec3 at, int count, double spread, double speed) {
        RandomSource r = level.random;
        int n = (int) (count * com.thormod.config.ThorConfig.PARTICLE_DENSITY.get());
        for (int i = 0; i < n; i++) {
            level.addParticle(type, at.x + r.nextGaussian() * spread * 0.5, at.y + r.nextGaussian() * spread * 0.5,
                    at.z + r.nextGaussian() * spread * 0.5, r.nextGaussian() * speed,
                    r.nextGaussian() * speed, r.nextGaussian() * speed);
        }
    }

    // ---- ticking ----

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase != TickEvent.Phase.END || mc.level == null || mc.isPaused()) return;

        for (Player p : mc.level.players()) {
            State s = STATES.get(p.getId());
            if (s == null || s.injury == Injury.NONE) continue;
            int t = (int) (ClientState.ticks - s.start);
            s.walkOld = s.walk;
            double dx = p.getX() - p.xOld, dz = p.getZ() - p.zOld;
            float speed = (float) Math.sqrt(dx * dx + dz * dz);
            s.walk += speed * 2;
            s.moving += (Math.min(1, speed * 25) - s.moving) * 0.25F;
            if (t < s.injury.scene) {
                beat(p, s, t);
                p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
                if (p == mc.player) { // side-on view of the attacker
                    p.setYRot(s.yaw + 75);
                    p.setXRot(18);
                }
            } else {
                if (p == mc.player) restoreCamera(mc, s);
                if (s.injury.crawls) p.setForcedPose(Pose.SWIMMING);
                // the stumps drip for a while
                if (s.injury.parts != 0 && s.progress(0) < 0.25F && t % 6 == 0) {
                    chunks(p, p.position().add(0, s.injury.crawls ? 0.25 : 0.9, 0), 1, colorOf(s.injury));
                }
            }
        }

        for (Debris d : new ArrayList<>(DEBRIS)) {
            d.old = d.pos;
            d.oldSpin = d.spin;
            if (++d.age > d.life) {
                DEBRIS.remove(d);
                continue;
            }
            if (d.floatTicks > 0 && d.age < d.floatTicks) { // carried upward before dropping
                d.pos = d.pos.add(d.velocity);
                d.velocity = d.velocity.scale(0.96);
                d.spin += d.spinSpeed;
                continue;
            }
            if (d.grounded) continue;
            Vec3 next = d.pos.add(d.velocity);
            BlockPos below = BlockPos.containing(next.x, next.y - 0.15, next.z);
            if (!mc.level.getBlockState(below).getCollisionShape(mc.level, below).isEmpty()) {
                if (d.velocity.y < -0.25) {
                    d.velocity = new Vec3(d.velocity.x * 0.5, -d.velocity.y * 0.35, d.velocity.z * 0.5);
                } else {
                    d.grounded = true;
                    d.spin = 90; // comes to rest lying flat
                }
            } else {
                d.pos = next;
                d.velocity = d.velocity.scale(0.98).add(0, -0.05, 0);
                d.spin += d.spinSpeed;
            }
            if (d.parts > 0 && d.age < 30 && d.age % 3 == 0) chunks(mc.player, d.pos, 1, FLESH);
        }
    }

    // ---- crawling and limping ----

    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent event) {
        State s = STATES.get(event.getEntity().getId());
        if (s == null || s.injury == Injury.NONE) return;
        var input = event.getInput();
        float speed = s.inScene() ? 0 : s.injury.moveSpeed;
        input.forwardImpulse *= speed;
        input.leftImpulse *= speed;
        input.shiftKeyDown = false;
        if (s.inScene() || s.injury.crawls || s.injury == Injury.FLATTENED || s.injury.lost(Parts.LEGS)) {
            input.jumping = false;
        }
    }

    private static boolean handBusy(Player player, InteractionHand hand) {
        State s = STATES.get(player.getId());
        if (s == null || s.injury == Injury.NONE) return false;
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        return s.inScene() || s.injury == Injury.FLATTENED
                || s.injury.lost(right ? Parts.RIGHT_ARM : Parts.LEFT_ARM);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onClick(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player != null && handBusy(player, event.getHand())) {
            event.setSwingHand(false);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        var player = Minecraft.getInstance().player;
        if (player != null && handBusy(player, event.getHand())) event.setCanceled(true);
    }

    // ---- the maimed body ----

    private static Rig.Skin skin(AbstractClientPlayer p, MultiBufferSource buffers, int light) {
        return new Rig.Skin(buffers, p.getSkinTextureLocation(), "slim".equals(p.getModelName()), light);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void renderBody(RenderPlayerEvent.Pre event) {
        State s = STATES.get(event.getEntity().getId());
        if (s == null || s.injury == Injury.NONE || !(event.getEntity() instanceof AbstractClientPlayer p)) return;
        event.setCanceled(true); // we draw the jointed body instead
        if (p.isInvisible()) return;

        float partial = event.getPartialTick();
        float age = s.age(partial);
        Injury kind = s.injury;
        float grown = Injury.growth(s.progress(partial));
        float facing = s.inScene() ? s.yaw : Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
        // ease from the scene's direction to the player's own
        float yaw = Mth.rotLerp(Poses.ease(kind.scene, kind.scene + 15, age), s.yaw, facing);
        float walk = Mth.lerp(partial, s.walkOld, s.walk);
        Rig.Pose pose = Poses.get(kind, age, walk, s.moving, grown);

        float[] growth = {1, 1, 1, 1, 1};
        int[] parts = {Parts.HEAD, Parts.RIGHT_ARM, Parts.LEFT_ARM, Parts.RIGHT_LEG, Parts.LEFT_LEG};
        for (int i = 0; i < 5; i++) {
            if (kind.lost(parts[i]) && age >= kind.popTick(parts[i])) growth[i] = age < kind.scene ? 0 : grown;
        }

        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        Rig.Skin skin = skin(p, buffers, light);
        float heal = s.progress(partial);
        if (kind == Injury.BURNED) {
            skin.r = skin.g = skin.b = Mth.lerp(heal, age < 20 ? 0.6F : 0.22F, 1);
        } else if (kind == Injury.FROZEN) {
            skin.r = Mth.lerp(heal, 0.55F, 1);
            skin.g = Mth.lerp(heal, 0.8F, 1);
        } else if (kind == Injury.DROWNED || kind == Injury.SUFFOCATED) {
            skin.r = skin.g = Mth.lerp(heal, 0.7F, 1);
        }

        stack.pushPose();
        if (kind == Injury.FLATTENED && age >= 18) {
            float back = Injury.growth(s.progress(partial));
            stack.scale(1.6F - 0.6F * back, 0.15F + 0.85F * back, 1.6F - 0.6F * back);
        }
        // Parts being dragged away, still joined by strands.
        for (int i = 0; i < 5; i++) {
            int part = parts[i];
            int pop = kind.popTick(part);
            if (!kind.lost(part) || kind == Injury.BLOWN_APART || age >= pop + 14) continue;
            float pull = Poses.ease(pop * 0.45F, pop, age);
            if (pull <= 0) continue;
            float[] from = Rig.attachment(pose, yaw, part);
            float[] off = pullOffset(kind, part, pull, yaw);
            float[] to = {from[0] + off[0], from[1] + off[1], from[2] + off[2]};
            Rig.strands(stack, buffers, from, to, pull, age - pop, colorOf(kind), light, p.getId() * 31 + part);
            if (age < pop) { // still hanging on: draw it out there, and hide it on the body
                growth[i] = 0;
                stack.pushPose();
                stack.translate(to[0], to[1] - (part == Parts.HEAD ? -0.2F : 0.35F), to[2]);
                stack.mulPose(Axis.YP.rotationDegrees(-yaw));
                if (kind == Injury.ZOMBIE_BITE || kind == Injury.VENOM_LEG || kind == Injury.SHOT_LEG) {
                    stack.translate(0, 0.3F, 0);
                    stack.mulPose(Axis.XP.rotationDegrees(-80));
                }
                Rig.drawPiece(stack, skin, part);
                stack.popPose();
            }
        }
        Rig.draw(stack, skin, pose, yaw, growth);
        stack.popPose();
    }

    // ---- severed pieces ----

    @SubscribeEvent
    public static void renderDebris(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || DEBRIS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = event.getPartialTick();
        Vec3 eye = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        for (Debris d : DEBRIS) {
            Vec3 at = d.old.lerp(d.pos, partial);
            int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(at.x, at.y + 0.2, at.z));
            float spin = d.grounded ? 90 : Mth.lerp(partial, d.oldSpin, d.spin);
            pose.pushPose();
            pose.translate(at.x - eye.x, at.y - eye.y, at.z - eye.z);
            pose.mulPose(Axis.YP.rotationDegrees(-d.facing));
            pose.mulPose(Axis.XP.rotationDegrees(spin));
            if (d.parts == 0) {
                mc.getItemRenderer().renderStatic(ARROW, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY,
                        pose, buffers, mc.level, 0);
            } else if (d.parts < 0) {
                Rig.cube(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(Rig.WHITE)), 0, 0.03F, 0,
                        0.03F, d.grounded ? 0.012F : 0.03F, 0.03F, d.color, light);
            } else if (mc.level.getEntity(d.owner) instanceof AbstractClientPlayer owner) {
                pose.translate(0, 0.14F, 0);
                Rig.drawPiece(pose, skin(owner, buffers, light), d.parts);
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.values().forEach(s -> restoreCamera(Minecraft.getInstance(), s));
        STATES.clear();
        DEBRIS.clear();
    }
}
