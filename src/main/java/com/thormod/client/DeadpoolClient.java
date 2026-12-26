package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thormod.ThorMod;
import com.thormod.deadpool.Injury;
import com.thormod.deadpool.Injury.Parts;
import com.thormod.network.Net;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.thormod.deadpool.DeadpoolManager;
import com.thormod.config.ThorConfig;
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
        private Ragdoll ragdoll;
        private Vec3 origin = Vec3.ZERO;   // where the scene started
        private CameraType beforeHead;
        private int arrowSide = -1;
        private long arrowStart;

        public boolean arrowed() {
            return arrowSide >= 0 && ClientState.ticks - arrowStart < DeadpoolManager.ARROW_TICKS;
        }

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
        Ragdoll body;       // physics for a severed part
        Vec3 pos, old, velocity;
        float spin, oldSpin, spinSpeed, facing;
        int age, life, floatTicks;
        boolean grounded;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();
    private static final List<Debris> DEBRIS = new ArrayList<>();
    private static final ItemStack ARROW = new ItemStack(Items.ARROW);
    private static final int GUM = 0xFF9EC0, VENOM = 0x8FE05A, GOO = 0xB070E0, LAVA_COLOR = 0xFF9A30,
            SAND = 0xE3CF8A, SOOT = 0x555560;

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
        return switch (kind) {
            case SPIDER, CAVE_SPIDER, SLIME -> VENOM;
            case WITCH, SHULKER, ENDERMAN, ENDERMITE -> GOO;
            case LAVA, MAGMA_CUBE -> LAVA_COLOR;
            case HUSK -> SAND;
            case WITHER, WITHER_SKELETON -> SOOT;
            default -> GUM;
        };
    }

    // ---- messages ----

    public static State get(int id) {
        return STATES.computeIfAbsent(id, k -> new State());
    }

    public static void sync(Net.Deadpool msg) {
        State s = get(msg.entityId());
        Injury before = s.injury;
        s.powers = msg.powers();
        s.injury = Injury.byOrdinal(msg.injury());
        s.total = Math.max(1, msg.total());
        s.start = ClientState.ticks - (msg.total() - msg.left());

        Minecraft mc = Minecraft.getInstance();
        if (s.injury == Injury.NONE || msg.fresh()) s.ragdoll = null;
        if (s.injury == Injury.NONE) restoreHead(mc, s);
        if (msg.fresh()) s.arrowSide = -1;
        if (s.injury == Injury.NONE) restoreCamera(mc, s);
        if (mc.level == null || !(mc.level.getEntity(msg.entityId()) instanceof Player p)) return;
        if (before.crawls() && !s.injury.crawls()) p.setForcedPose(null);
        if (msg.fresh()) {
            s.attackerId = msg.attackerId();
            s.yaw = msg.yaw();
            s.walk = s.walkOld = s.moving = 0;
            s.origin = p.position();
            if (p == mc.player && s.injury.scene > 20) { // watch it happen, from the side
                if (s.camera == null) s.camera = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        } else if (s.injury == Injury.NONE && before != Injury.NONE) {
            s.attackerId = -1;
            sound(p, SoundEvents.PLAYER_LEVELUP, 0.4F, 1.4F);
        }
    }

    private static void restoreHead(Minecraft mc, State s) {
        if (s.beforeHead != null) {
            mc.options.setCameraType(s.beforeHead);
            s.beforeHead = null;
        }
    }

    private static void restoreCamera(Minecraft mc, State s) {
        if (s.camera != null) {
            mc.options.setCameraType(s.camera);
            s.camera = null;
        }
    }

    /** Sounds and bursts timed to the scene. The mob's own voice comes from the server. */
    private static void beat(Player p, State s, int t) {
        ClientLevel level = (ClientLevel) p.level();
        Injury kind = s.injury;
        Vec3 mid = p.position().add(0, 1.0, 0);
        int pop = kind.pop;
        switch (kind.move) {
            case HOIST, TUG, HEAD_PULL, HEAD_THROW -> {
                if (t > pop / 2 && t < pop && t % 5 == 0) sound(p, SoundEvents.SLIME_SQUISH, 0.7F, 0.6F + t * 0.012F);
            }
            case CHOP, COLLAR -> {
                if (t == pop - 4 || (kind.move == Injury.Move.COLLAR && t == pop + 14)) {
                    sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1.4F, 0.7F);
                }
            }
            case SWALLOW -> {
                if (t % 7 == 0 && t < pop) sound(p, SoundEvents.SLIME_SQUISH, 1.2F, 0.6F);
                if (t == pop) sound(p, SoundEvents.PLAYER_BURP, 1.4F, 0.8F);
            }
            case SHOT -> {
                if (t == pop - 4) sound(p, SoundEvents.ARROW_SHOOT, 1.6F, 0.7F);
                if (t == pop) sound(p, SoundEvents.ARROW_HIT, 1.6F, 0.8F);
            }
            case TOSS -> {
                if (t == 4) sound(p, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.6F);
                if (t == kind.scene - 6) {
                    sound(p, SoundEvents.PLAYER_BIG_FALL, 1.4F, 0.8F);
                    burst(level, ParticleTypes.POOF, p.position(), 20, 0.7, 0.08);
                }
            }
            case LEVITATE -> {
                if (t % 4 == 0 && t < pop) burst(level, ParticleTypes.END_ROD, mid, 3, 0.6, 0.02);
                if (t == pop) sound(p, SoundEvents.PLAYER_BIG_FALL, 1.4F, 0.9F);
            }
            case SWARM -> {
                if (t % 6 == 0 && t < pop) sound(p, SoundEvents.SILVERFISH_STEP, 1.4F, 1.3F);
            }
            case SQUISH -> {
                if (t == 19) {
                    sound(p, SoundEvents.SLIME_SQUISH, 2.0F, 0.5F);
                    burst(level, ParticleTypes.CLOUD, p.position().add(0, 0.1, 0), 40, 0.7, 0.12);
                }
            }
            case MELT -> {
                if (t % 7 == 0) {
                    sound(p, kind == Injury.LAVA ? SoundEvents.LAVA_POP : SoundEvents.SLIME_SQUISH, 1.0F, 0.7F);
                    chunks(p, p.position().add(0, 0.3, 0), 2, colorOf(kind));
                }
            }
            case FALL -> {
                if (t == 1) {
                    sound(p, SoundEvents.BONE_BLOCK_BREAK, 1.4F, 0.9F);
                    burst(level, ParticleTypes.POOF, p.position(), 16, 0.5, 0.06);
                }
            }
            case POP -> {
                if (t == pop) {
                    sound(p, SoundEvents.GENERIC_EXPLODE, 0.7F, 1.5F);
                    burst(level, ParticleTypes.POOF, mid, 30, 0.6, 0.12);
                }
            }
            case ROAST -> {
                if (t % 4 == 0) burst(level, kind == Injury.WITHER ? ParticleTypes.SMOKE : ParticleTypes.FLAME,
                        mid, 7, 0.6, 0.02);
                if (t == 2) sound(p, SoundEvents.PLAYER_HURT_ON_FIRE, 1.0F, 0.9F);
            }
            case DROWN -> {
                if (t % 10 == 0) burst(level, ParticleTypes.BUBBLE_POP, mid.add(0, 0.6, 0), 8, 0.3, 0.03);
            }
            case FREEZE -> {
                if (t % 6 == 0) burst(level, ParticleTypes.SNOWFLAKE, mid, 8, 0.6, 0.01);
                if (t == 30) sound(p, SoundEvents.GLASS_PLACE, 1.2F, 0.7F);
            }
            case ZAP -> {
                if (t % 3 == 0) burst(level, ModRegistry.SPARK.get(), mid, 8, 0.6, 0.1);
                if (t == 1) sound(p, ModRegistry.STRIKE.get(), 1.0F, 1.2F);
            }
            default -> {
                if (t == 2) sound(p, SoundEvents.PLAYER_ATTACK_CRIT, 1.2F, 0.7F);
            }
        }
        // the moment each part comes free
        if (kind.headOnly()) {
            if (t == pop) {
                sound(p, SoundEvents.ITEM_PICKUP, 1.6F, 0.5F);
                leaveBody(p, s);
            }
            return;
        }
        for (int part : new int[]{Parts.RIGHT_ARM, Parts.LEFT_ARM, Parts.RIGHT_LEG, Parts.LEFT_LEG}) {
            if (!kind.lost(part) || t != Math.max(1, kind.popTick(part))) continue;
            sound(p, SoundEvents.ITEM_PICKUP, 1.6F, 0.6F); // a cartoon pop
            float[] at = Rig.attachment(Poses.get(kind, t, 0, 0, 0, distance(p, s)), s.yaw, part);
            chunks(p, p.position().add(at[0], at[1], at[2]), 8, colorOf(kind));
            if (kind.move != Injury.Move.MELT) {
                float[] off = pullOffset(kind, part, 1, s.yaw);
                RandomSource r = level.random;
                Vec3 velocity = kind.move == Injury.Move.POP
                        ? new Vec3(r.nextGaussian() * 0.22, 0.35 + r.nextDouble() * 0.25, r.nextGaussian() * 0.22)
                        : new Vec3(off[0] * 0.2, 0.15 + off[1] * 0.1, off[2] * 0.2);
                sever(p, part, p.position().add(at[0] + off[0], at[1] + off[1], at[2] + off[2]), velocity);
            }
        }
    }

    private static float distance(Player p, State s) {
        var mob = p.level().getEntity(s.attackerId);
        return mob == null ? s.injury.reachOr(1) : (float) mob.position().subtract(s.origin).horizontalDistance();
    }

    /** The body left behind when the head goes: it flops over and fades after a few seconds. */
    private static void leaveBody(Player p, State s) {
        if (DEBRIS.size() >= 220) DEBRIS.remove(0);
        Debris d = new Debris();
        d.owner = p.getId();
        d.parts = -2;
        d.body = Ragdoll.body(s.origin, s.yaw, Vec3.directionFromRotation(0, s.yaw).scale(-0.05));
        d.pos = d.old = s.origin;
        d.life = 80;
        DEBRIS.add(d);
    }

    /** How far, and which way, a part has been drawn from the body. */
    private static float[] pullOffset(Injury kind, int part, float pull, float yaw) {
        Vec3 f = Vec3.directionFromRotation(0, yaw);              // toward the attacker
        Vec3 r = Vec3.directionFromRotation(0, yaw + 90);         // the player's right
        double side = part == Parts.LEFT_ARM || part == Parts.LEFT_LEG ? -1 : 1;
        Vec3 v = switch (kind.move) {
            case HOIST -> new Vec3(0, -0.45, 0);
            case TUG, DRAG -> f.scale(0.5);
            case SHOT -> f.scale(-0.6);
            case MELT -> new Vec3(0, -0.3, 0).add(r.scale(side * 0.15));
            default -> r.scale(side * 0.45).add(0, -0.1, 0);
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
        chunks(p, p.position().add(0, 1, 0), 3, GUM);
    }

    private static void sever(Player p, int part, Vec3 at, Vec3 velocity) {
        int seconds = ThorConfig.PART_SECONDS.get();
        if (seconds == 0) return;
        // keep the world tidy even when parts never expire
        if (DEBRIS.stream().filter(d -> d.body != null).count() >= 60) {
            DEBRIS.stream().filter(d -> d.body != null).findFirst().ifPresent(DEBRIS::remove);
        }
        piece(p, part, 0, Vec3.ZERO, 0, 0);
        Debris d = DEBRIS.get(DEBRIS.size() - 1);
        d.body = Ragdoll.piece(part, at, p.yBodyRot, velocity);
        d.pos = d.old = at;
        d.life = seconds >= ThorConfig.NEVER ? Integer.MAX_VALUE : seconds * 20;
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
            if (s == null) continue;
            if (s.arrowSide >= 0) tickArrow(mc, p, s);
            if (s.injury == Injury.NONE) continue;
            headView(mc, p, s);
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
                if (s.injury.crawls()) p.setForcedPose(Pose.SWIMMING);
                if (s.injury.limp() && s.total - t > 25 && t >= s.injury.scene) {
                    if (s.ragdoll == null) {
                        Vec3 push = Vec3.directionFromRotation(0, s.yaw).scale(-0.09);
                        s.ragdoll = Ragdoll.body(p.position(), s.yaw, push);
                    }
                    s.ragdoll.follow(p.position());
                    s.ragdoll.tick(mc.level);
                } else {
                    s.ragdoll = null;
                }
                // the stumps drip for a while
                if (s.injury.parts != 0 && s.progress(0) < 0.15F && t % 10 == 0) {
                    chunks(p, p.position().add(0, s.injury.crawls() ? 0.25 : 0.9, 0), 1, colorOf(s.injury));
                }
            }
        }

        for (Debris d : new ArrayList<>(DEBRIS)) {
            d.old = d.pos;
            d.oldSpin = d.spin;
            if (d.body != null) {
                if (++d.age > d.life) DEBRIS.remove(d);
                else {
                    d.body.tick(mc.level);
                    d.pos = d.body.centre(1);
                }
                continue;
            }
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
        }
    }

    /** Once the head is off, the player IS the head: first person, looking back at the body. */
    private static void headView(Minecraft mc, Player p, State s) {
        if (p != mc.player || !s.injury.headOnly()) return;
        int t = (int) (ClientState.ticks - s.start);
        if (t == s.injury.pop + 12) {
            if (s.beforeHead == null) s.beforeHead = s.camera != null ? s.camera : mc.options.getCameraType();
            s.camera = null;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            Vec3 back = s.origin.subtract(p.position());
            p.setYRot((float) Math.toDegrees(Math.atan2(-back.x, back.z)));
            p.setXRot(-8);
        }
    }

    // ---- arrow in the head ----

    public static void headArrow(Net.HeadArrow msg) {
        State s = get(msg.entityId());
        if (msg.side() < 0) restoreCamera(Minecraft.getInstance(), s);
        s.arrowSide = msg.side();
        s.arrowStart = ClientState.ticks - msg.age();
    }

    private static void tickArrow(Minecraft mc, Player p, State s) {
        int t = (int) (ClientState.ticks - s.arrowStart);
        if (t >= DeadpoolManager.ARROW_TICKS) {
            s.arrowSide = -1;
            if (p == mc.player && s.injury == Injury.NONE) restoreCamera(mc, s);
            return;
        }
        if (t == DeadpoolManager.DAZED_TICKS - 10 && p == mc.player) { // step outside to watch the pull
            if (s.camera == null) s.camera = mc.options.getCameraType();
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        }
        if (t == DeadpoolManager.DAZED_TICKS + 8) sound(p, SoundEvents.SLIME_SQUISH, 1.2F, 0.6F);
        if (t == DeadpoolManager.DAZED_TICKS + 22) {
            sound(p, SoundEvents.ARROW_HIT, 1.2F, 1.4F);
            chunks(p, p.position().add(0, p.getEyeHeight(), 0), 12, GUM);
            piece(p, 0, p.getEyeHeight(), new Vec3(0, 0.1, 0), 30, 0);
        }
    }

    /** Stagger with the hands near the head, then reach for the arrow on its side and yank. */
    private static Rig.Pose arrowPose(int side, float t) {
        Rig.Pose p = new Rig.Pose();
        float sway = Mth.sin(t * 0.13F), sway2 = Mth.sin(t * 0.21F + 1);
        float reach = Poses.ease(DeadpoolManager.DAZED_TICKS - 8, DeadpoolManager.DAZED_TICKS + 8, t);
        float pull = Poses.ease(DeadpoolManager.DAZED_TICKS + 12, DeadpoolManager.DAZED_TICKS + 22, t);
        float done = Poses.ease(DeadpoolManager.DAZED_TICKS + 24, DeadpoolManager.ARROW_TICKS, t);
        float dazed = 1 - reach;
        p.roll = sway * 11 * dazed;
        p.pitch = sway2 * 9 * dazed;
        p.spine = 0.12F * dazed;
        p.head = (0.2F + sway2 * 0.25F) * dazed;
        p.headTurn = sway * 0.35F * dazed;
        p.rax = (-0.5F - sway * 0.4F) * dazed;
        p.lax = (-1.9F + sway2 * 0.3F) * dazed;
        p.raz = 0.45F * dazed;
        p.rlx = sway * 0.35F * dazed;
        p.llx = -sway * 0.35F * dazed;
        p.hip = 0.66F;
        float k = reach * (1 - done);
        switch (side) {
            case 0 -> { // front: both hands to the shaft, head snaps back
                p.rax += (-2.0F - 0.3F * pull + 0.9F * pull) * k;
                p.lax += (-2.0F + 0.6F * pull) * k;
                p.raz -= 0.35F * k;
                p.laz += 0.35F * k;
                p.head -= 0.45F * pull * k;
            }
            case 1 -> { // back: double over and reach behind
                p.spine += 0.75F * k;
                p.pitch += 14 * k;
                p.head += 0.6F * k;
                p.rax += (-3.45F + 0.8F * pull) * k;
                p.raz -= 0.25F * k;
                p.lax += -0.6F * k;
            }
            case 2 -> { // left: tip toward it and pull outward with the left hand
                p.roll -= 20 * k;
                p.lax += (-2.6F + 0.9F * pull) * k;
                p.laz -= (0.55F + 0.9F * pull) * k;
            }
            default -> {
                p.roll += 20 * k;
                p.rax += (-2.6F + 0.9F * pull) * k;
                p.raz += (0.55F + 0.9F * pull) * k;
            }
        }
        return p;
    }

    /** The arrow itself, in head space. It slides out as it is pulled. */
    private static void drawHeadArrow(PoseStack stack, MultiBufferSource buffers, int side, float t, int light) {
        if (t >= DeadpoolManager.DAZED_TICKS + 22) return;
        float out = 5 * Poses.ease(DeadpoolManager.DAZED_TICKS + 8, DeadpoolManager.DAZED_TICKS + 22, t);
        stack.pushPose();
        stack.translate(0, -4 / 16F, 0);
        float turn = side == 0 ? 0 : side == 1 ? 180 : side == 2 ? -90 : 90;
        stack.mulPose(Axis.YP.rotationDegrees(turn)); // local -z now points where it came from
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(Rig.WHITE));
        float px = 1 / 16F;
        Rig.cube(stack, buffer, 0, 0, -(6.5F + out) * px, 0.45F * px, 0.45F * px, 4.5F * px, 0x8A6236, light);
        for (int i = 0; i < 3; i++) {
            Rig.cube(stack, buffer, 0, 0, -(9 + i + out) * px, 1.6F * px - i * 0.2F * px, 0.2F * px, 0.45F * px,
                    0xEDEDED, light);
            Rig.cube(stack, buffer, 0, 0, -(9 + i + out) * px, 0.2F * px, 1.6F * px - i * 0.2F * px, 0.45F * px,
                    0xEDEDED, light);
        }
        stack.popPose();
    }

    // ---- crawling and limping ----

    @SubscribeEvent
    public static void onMovement(MovementInputUpdateEvent event) {
        State s = STATES.get(event.getEntity().getId());
        if (s == null) return;
        var input = event.getInput();
        if (s.injury == Injury.NONE) {
            if (!s.arrowed()) return;
            // stumbling: the legs do not listen
            float t = ClientState.ticks - s.arrowStart;
            boolean dazed = t < DeadpoolManager.DAZED_TICKS - 10;
            input.forwardImpulse = dazed ? input.forwardImpulse * 0.2F + Mth.sin(t * 0.07F) * 0.25F : 0;
            input.leftImpulse = dazed ? input.leftImpulse * 0.2F + Mth.sin(t * 0.11F + 2) * 0.3F : 0;
            input.jumping = false;
            return;
        }
        float speed = s.inScene() ? 0 : s.injury.moveSpeed();
        input.forwardImpulse *= speed;
        input.leftImpulse *= speed;
        input.shiftKeyDown = false;
        if (s.inScene() || s.injury.crawls() || s.injury.move == Injury.Move.SQUISH || s.injury.lost(Parts.LEGS)) {
            input.jumping = false;
        }
    }

    private static boolean handBusy(Player player, InteractionHand hand) {
        State s = STATES.get(player.getId());
        if (s == null) return false;
        if (s.arrowed()) return true;
        if (s.injury == Injury.NONE) return false;
        boolean right = (hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        return s.inScene() || s.injury.move == Injury.Move.SQUISH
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

    private static void renderArrowed(RenderPlayerEvent.Pre event, AbstractClientPlayer p, State s) {
        float partial = event.getPartialTick();
        float t = ClientState.ticks - s.arrowStart + partial;
        float yaw = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        int side = s.arrowSide;
        Rig.draw(stack, skin(p, buffers, light), arrowPose(side, t), yaw, new float[]{1, 1, 1, 1, 1},
                head -> drawHeadArrow(head, buffers, side, t, light));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void renderBody(RenderPlayerEvent.Pre event) {
        State s = STATES.get(event.getEntity().getId());
        if (s == null || !(event.getEntity() instanceof AbstractClientPlayer p)) return;
        if (s.injury == Injury.NONE) {
            if (s.arrowed()) {
                event.setCanceled(true);
                if (!p.isInvisible()) renderArrowed(event, p, s);
            }
            return;
        }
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
        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        Rig.Skin skin = skin(p, buffers, light);
        float heal = s.progress(partial);
        if (kind.move == Injury.Move.ROAST) {
            skin.r = skin.g = skin.b = Mth.lerp(heal, age < 20 ? 0.65F : 0.35F, 1);
        } else if (kind.move == Injury.Move.FREEZE) {
            skin.r = Mth.lerp(heal, 0.55F, 1);
            skin.g = Mth.lerp(heal, 0.8F, 1);
        } else if (kind.move == Injury.Move.DROWN) {
            skin.r = skin.g = Mth.lerp(heal, 0.75F, 1);
        }

        if (kind.headOnly() && age >= kind.pop) {
            renderFromHead(stack, skin, p, s, partial);
            return;
        }

        Rig.Pose pose = Poses.get(kind, age, walk, s.moving, grown, distance(p, s));
        float[] growth = {1, 1, 1, 1, 1};
        int[] parts = {Parts.RIGHT_ARM, Parts.LEFT_ARM, Parts.RIGHT_LEG, Parts.LEFT_LEG};
        for (int i = 0; i < 4; i++) {
            if (!kind.headOnly() && kind.lost(parts[i]) && age >= kind.popTick(parts[i])) {
                growth[i + 1] = age < kind.scene ? 0 : grown;
            }
        }
        if (s.ragdoll != null) {
            s.ragdoll.drawBody(stack, skin, growth, p.getPosition(partial), partial);
            return;
        }
        if (kind.limp() && age >= kind.scene && s.total - age <= 25) { // picking yourself up
            pose = Rig.Pose.mix(pose, new Rig.Pose(), Poses.ease(s.total - 25, s.total, age));
        }

        stack.pushPose();
        if (kind.move == Injury.Move.SQUISH && age >= 19) {
            float back = grown;
            stack.scale(1.6F - 0.6F * back, 0.15F + 0.85F * back, 1.6F - 0.6F * back);
        }
        if (kind.headOnly()) { // the head stretches away from the shoulders before it pops off
            float pull = Poses.ease(kind.pop * 0.6F, kind.pop, age);
            if (pull > 0) {
                float[] from = Rig.attachment(pose, yaw, Parts.HEAD);
                float[] to = {from[0], from[1] + 0.35F * pull, from[2]};
                Rig.strands(stack, buffers, from, to, pull, -1, colorOf(kind), light, p.getId());
                growth[0] = 0;
                stack.pushPose();
                stack.translate(to[0], to[1] + 0.22F, to[2]);
                stack.mulPose(Axis.YP.rotationDegrees(-yaw));
                Rig.drawPiece(stack, skin, Parts.HEAD);
                stack.popPose();
            }
        }
        // Parts being dragged away, still joined by the stretch.
        for (int i = 0; i < 4; i++) {
            int part = parts[i];
            int pop = kind.popTick(part);
            if (kind.headOnly() || !kind.lost(part) || kind.move == Injury.Move.POP || age >= pop + 10) continue;
            float pull = Poses.ease(pop * 0.55F, pop, age);
            if (pull <= 0) continue;
            float[] from = Rig.attachment(pose, yaw, part);
            float[] off = pullOffset(kind, part, pull, yaw);
            float[] to = {from[0] + off[0], from[1] + off[1], from[2] + off[2]};
            Rig.strands(stack, buffers, from, to, pull, age - pop, colorOf(kind), light, p.getId() * 31 + part);
            if (age < pop) { // still hanging on: draw it out there, and hide it on the body
                growth[i + 1] = 0;
                stack.pushPose();
                stack.translate(to[0], to[1], to[2]);
                stack.mulPose(Axis.YP.rotationDegrees(-yaw));
                boolean arm = i < 2;
                if (arm && kind.move != Injury.Move.MELT && kind.move != Injury.Move.SHOT) {
                    stack.mulPose(Axis.XP.rotationDegrees(-90)); // held out level
                    stack.translate(0, -0.25F, 0);
                } else {
                    stack.translate(0, -0.33F, 0);
                }
                Rig.drawPiece(stack, skin, part);
                stack.popPose();
            }
        }
        Rig.draw(stack, skin, pose, yaw, growth);
        stack.popPose();
    }

    /** Head only: it flies to where it lands, then a new body grows out of it and stands up. */
    private static void renderFromHead(PoseStack stack, Rig.Skin skin, AbstractClientPlayer p, State s,
                                       float partial) {
        float since = s.age(partial) - s.injury.pop;
        float grow = s.progress(partial);
        Vec3 here = p.getPosition(partial);
        float yaw = s.inScene() ? s.yaw : Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
        Vec3 front = Vec3.directionFromRotation(0, yaw);
        Vec3 back = front.scale(-1);
        Vec3 side = Vec3.directionFromRotation(0, yaw - 90); // the player's left
        float stand = Poses.ease(0.85F, 1, grow);

        Vec3 neck = new Vec3(0, Mth.lerp(stand, 0.02F, 1.4F), 0);
        if (since < 12) { // the throw: an arc from the old shoulders to here
            float k = since / 12F;
            neck = s.origin.add(0, 1.6, 0).subtract(here).scale(1 - k).add(0, Mth.sin(k * Mth.PI) * 1.3 + 0.02, 0);
        }
        Vec3 up = since < 12
                ? new Vec3(Mth.sin(since * 0.5F) * 0.46, Mth.cos(since * 0.5F) * 0.46, 0) : new Vec3(0, 0.46, 0);
        Rig.bone(stack, skin, Rig.Bone.HEAD, neck, neck.add(up), side, 1);
        if (since < 12) return;

        float torso = Poses.ease(0.05F, 0.4F, grow);
        float arms = Poses.ease(0.3F, 0.65F, grow);
        float legs = Poses.ease(0.55F, 0.85F, grow);
        Vec3 down = new Vec3(0, -1, 0);
        Vec3 spine = back.scale(1 - stand).add(down.scale(stand)).normalize();
        Vec3 hip = neck.add(spine.scale(0.68 * torso));
        Rig.bone(stack, skin, Rig.Bone.TORSO, neck, neck.add(spine.scale(0.68)), side, torso);
        Vec3 shoulder = neck.add(spine.scale(0.06));
        for (int k = -1; k <= 1; k += 2) { // -1 right, 1 left
            Vec3 arm = shoulder.add(side.scale(0.34 * k));
            Vec3 armWay = back.add(side.scale(0.35 * k)).scale(1 - stand).add(down.scale(stand)).normalize();
            Rig.bone(stack, skin, k < 0 ? Rig.Bone.RIGHT_ARM : Rig.Bone.LEFT_ARM, arm,
                    arm.add(armWay.scale(0.66)), side, arms);
            Vec3 leg = hip.add(side.scale(0.12 * k));
            Rig.bone(stack, skin, k < 0 ? Rig.Bone.RIGHT_LEG : Rig.Bone.LEFT_LEG, leg,
                    leg.add(spine.scale(0.7)), side, legs);
        }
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
            if (d.body != null) {
                if (mc.level.getEntity(d.owner) instanceof AbstractClientPlayer owner) {
                    pose.pushPose();
                    pose.translate(-eye.x, -eye.y, -eye.z);
                    Rig.Skin worn = skin(owner, buffers, light);
                    if (d.parts == -2) {
                        d.body.drawBody(pose, worn, new float[]{0, 1, 1, 1, 1}, Vec3.ZERO, partial);
                    } else {
                        d.body.drawPiece(pose, worn, d.parts, Vec3.ZERO, partial);
                    }
                    pose.popPose();
                }
                continue;
            }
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
            }
            pose.popPose();
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        STATES.values().forEach(s -> {
            restoreCamera(Minecraft.getInstance(), s);
            restoreHead(Minecraft.getInstance(), s);
        });
        STATES.clear();
        DEBRIS.clear();
    }
}
