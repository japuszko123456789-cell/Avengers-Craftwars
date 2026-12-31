package com.avengers.craftwars;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Server side of Iron Man: calling the suit, flight permission, and the weapons. */
public final class IronMan {
    /** Suit pieces in order: right arm, left arm, right leg, left leg, chest, helmet. */
    public static final int[] LEAVE = {8, 26, 42, 52, 66, 84}, ARRIVE = {30, 48, 62, 72, 88, 104};
    public static final int DONE = 106, BEAM_FROM = 18, BEAM_TO = 48;
    public static final int CUT_FROM = 6, CUT_TO = 26, CUT_LENGTH = 32, LAND_LENGTH = 36, LAND_FROZEN = 26;
    public static final double CUT_REACH = 10;
    public static final int BLAST_LENGTH = 18, BLAST_FIRE = 4;
    public static final double BOLT_SPEED = 2.2, BOLT_RANGE = 40;

    private static final Map<UUID, Integer> ASSEMBLING = new HashMap<>(); // ticks since the call
    private static final Map<UUID, Integer> BEAMS = new HashMap<>();
    private static final Set<UUID> GRANTED = new HashSet<>(); // players we allowed to float
    private static final Map<UUID, Cut> CUTS = new HashMap<>();
    private static final Map<UUID, Integer> LANDINGS = new HashMap<>();
    private static final UUID ARMOR = UUID.fromString("6f1e3a50-6f0d-4a8e-9d3b-2a4c1f7b9e11");
    private static final UUID TOUGHNESS = UUID.fromString("6f1e3a50-6f0d-4a8e-9d3b-2a4c1f7b9e12");

    private static final class Aim {
        final boolean right;
        int age;

        Aim(boolean right) {
            this.right = right;
        }
    }

    private static final class Bolt {
        final int id;
        final UUID owner;
        final ServerLevel level;
        final Vec3 dir;
        Vec3 at;
        double travelled;

        Bolt(int id, UUID owner, ServerLevel level, Vec3 at, Vec3 dir) {
            this.id = id;
            this.owner = owner;
            this.level = level;
            this.at = at;
            this.dir = dir;
        }
    }

    private static final Map<UUID, Aim> AIMING = new HashMap<>();
    private static final Map<UUID, Boolean> LAST_RIGHT = new HashMap<>();
    private static final List<Bolt> BOLTS = new ArrayList<>();
    private static int nextBolt;

    private static final class Cut {
        float yaw;
        int age;
        final Set<UUID> hit = new HashSet<>();
    }

    private record Bounce(AbstractArrow arrow, Vec3 velocity) {}

    private static final List<Bounce> BOUNCES = new ArrayList<>();

    /** A ping, some sparks, and the arrow flips back off the armour. */
    /** Sends an arrow back where the shield is facing, as yours. */
    static void reflect(ServerPlayer player, AbstractArrow arrow, Vec3 out) {
        arrow.setOwner(player);
        BOUNCES.add(new Bounce(arrow, out));
        sound(player, Sounds.RICOCHET.get(), 0.9f);
    }

    static void ricochet(ServerPlayer player, AbstractArrow arrow) {
        Vec3 in = arrow.getDeltaMovement();
        var random = player.getRandom();
        Vec3 out = in.scale(-0.3).add((random.nextDouble() - 0.5) * 0.4, 0.25 + random.nextDouble() * 0.15,
                (random.nextDouble() - 0.5) * 0.4);
        BOUNCES.add(new Bounce(arrow, out)); // applied after the arrow has finished its own tick
        player.serverLevel().sendParticles(ParticleTypes.CRIT, arrow.getX(), arrow.getY(), arrow.getZ(), 8,
                0.05, 0.05, 0.05, 0.25);
        sound(player, Sounds.RICOCHET.get(), 0.9f + random.nextFloat() * 0.3f);
    }

    public static void reset() {
        BOUNCES.clear();
        AIMING.clear();
        LAST_RIGHT.clear();
        BOLTS.clear();
        ASSEMBLING.clear();
        BEAMS.clear();
        GRANTED.clear();
        CUTS.clear();
        LANDINGS.clear();
    }

    /** Cancels flight, assembly and lasers, for power swaps, deaths and logins. */
    public static void stop(ServerPlayer player) {
        ASSEMBLING.remove(player.getUUID());
        AIMING.remove(player.getUUID());
        BEAMS.remove(player.getUUID());
        CUTS.remove(player.getUUID());
        LANDINGS.remove(player.getUUID());
        int flags = Power.flags(player);
        if ((flags & (Power.FLYING | Power.SUMMONING)) != 0) {
            Power.setFlags(player, flags & ~(Power.FLYING | Power.SUMMONING));
            Network.sync(player);
        }
        ground(player);
    }

    public static boolean use(ServerPlayer player, Ability ability) {
        if (!Power.isIron(player)) return false;
        return switch (ability) {
            case CALL -> call(player);
            case FLIGHT -> fly(player);
            case BLASTER -> blast(player);
            case UNIBEAM -> unibeam(player);
            case LASERS -> lasers(player);
            default -> false;
        };
    }

    private static boolean call(ServerPlayer player) {
        if (Power.suited(player) || ASSEMBLING.containsKey(player.getUUID())) return false;
        ASSEMBLING.put(player.getUUID(), 0);
        shed(player);
        Power.setFlags(player, Power.flags(player) | Power.SUMMONING);
        Network.sync(player);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_SUIT_UP, DONE + 12));
        return true;
    }

    /** The suit key: call it, or send it away. */
    public static void toggleSuit(ServerPlayer player) {
        if (ASSEMBLING.containsKey(player.getUUID())) return;
        if (!Power.suited(player)) {
            Abilities.use(player, Ability.CALL.ordinal());
            return;
        }
        BEAMS.remove(player.getUUID());
        CUTS.remove(player.getUUID());
        Power.setFlags(player, (Power.flags(player) | Power.SUIT_OFF) & ~(Power.FLYING | Power.MASK_OFF));
        Network.sync(player);
        ground(player);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_SUIT_DOWN, 40));
        sound(player, Sounds.SUIT_FLY.get(), 0.8f);
    }

    private static boolean fly(ServerPlayer player) {
        if (!Power.suited(player) || !Power.flying(player) && player.isInWater()) return false; // no take-off in water
        Power.setFlags(player, Power.flags(player) ^ Power.FLYING);
        Network.sync(player);
        if (Power.flying(player)) sound(player, Sounds.THRUST.get(), 1f);
        else ground(player);
        return true;
    }

    private static boolean blast(ServerPlayer player) {
        UUID id = player.getUUID();
        if (!Power.suited(player) || BEAMS.containsKey(id) || AIMING.containsKey(id)) return false;
        boolean right = !LAST_RIGHT.getOrDefault(id, false);
        LAST_RIGHT.put(id, right);
        AIMING.put(id, new Aim(right));
        Network.around(player, new Network.Anim(player.getId(),
                right ? Abilities.ANIM_BLAST_R : Abilities.ANIM_BLAST_L, BLAST_LENGTH));
        return true;
    }

    /** The bolt leaves the palm once the arm has come up. */
    private static void aiming(ServerPlayer p) {
        Aim aim = AIMING.get(p.getUUID());
        if (aim == null) return;
        if (!p.isAlive() || !Power.isIron(p) || !Power.suited(p)) {
            AIMING.remove(p.getUUID());
            return;
        }
        if (++aim.age < BLAST_FIRE) return;
        AIMING.remove(p.getUUID());
        LivingEntity target = Abilities.aim(p, BOLT_RANGE);
        Vec3 to = target != null ? target.getBoundingBox().getCenter() : p.pick(BOLT_RANGE, 1f, false).getLocation();
        Vec3 look = p.getLookAngle();
        Vec3 side = Vec3.directionFromRotation(0, p.getYRot() + 90).scale(aim.right ? 0.3 : -0.3);
        Vec3 from = p.getEyePosition().add(look.scale(0.5)).add(side).add(0, -0.3, 0);
        Vec3 way = to.subtract(from);
        if (way.lengthSqr() < 0.01) way = look;
        Vec3 dir = way.normalize();
        Bolt bolt = new Bolt(nextBolt++, p.getUUID(), p.serverLevel(), from, dir);
        BOLTS.add(bolt);
        Network.around(p, new Network.Blast(p.getId(), bolt.id, from.add(dir.scale(BOLT_RANGE)), aim.right, false));
        float pitch = 0.95f + p.getRandom().nextFloat() * 0.1f;
        sound(p, Sounds.BLAST.get(), pitch);
        sound(p, Sounds.BLAST_ZAP.get(), pitch);
    }

    private static void bolts(MinecraftServer server) {
        for (Iterator<Bolt> it = BOLTS.iterator(); it.hasNext(); ) {
            Bolt bolt = it.next();
            ServerPlayer owner = server.getPlayerList().getPlayer(bolt.owner);
            if (owner == null || owner.serverLevel() != bolt.level) {
                it.remove();
                continue;
            }
            double step = Math.min(BOLT_SPEED, BOLT_RANGE - bolt.travelled);
            Vec3 next = bolt.at.add(bolt.dir.scale(step));
            HitResult wall = bolt.level.clip(new ClipContext(bolt.at, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, owner));
            Vec3 end = wall.getType() == HitResult.Type.MISS ? next : wall.getLocation();
            EntityHitResult hit = ProjectileUtil.getEntityHitResult(bolt.level, owner, bolt.at, end,
                    new AABB(bolt.at, end).inflate(1),
                    e -> e != owner && e instanceof LivingEntity living && living.isAlive() && !e.isSpectator()
                            && !owner.isAlliedTo(e));
            bolt.travelled += step;
            bolt.at = next;
            if (hit == null && wall.getType() == HitResult.Type.MISS && bolt.travelled < BOLT_RANGE) continue;
            if (hit != null) {
                end = hit.getEntity().getBoundingBox().getCenter();
                hit.getEntity().hurt(owner.damageSources().playerAttack(owner), 6f);
            }
            if (hit != null || wall.getType() != HitResult.Type.MISS) {
                bolt.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 8, 0.1, 0.1, 0.1, 0.15);
            }
            Network.around(owner, new Network.Blast(owner.getId(), bolt.id, end, false, true));
            it.remove();
        }
    }

    /** No armour goes on over the suit: whatever you wear drops at your feet. */
    private static void shed(ServerPlayer p) {
        if (!Power.isIron(p) || !(Power.suited(p) || ASSEMBLING.containsKey(p.getUUID()))) return;
        var worn = p.getInventory().armor;
        for (int i = 0; i < worn.size(); i++) {
            ItemStack stack = worn.get(i);
            if (stack.isEmpty()) continue;
            worn.set(i, ItemStack.EMPTY);
            p.drop(stack, false);
        }
    }

    private static boolean unibeam(ServerPlayer player) {
        if (!Power.suited(player)) return false;
        BEAMS.put(player.getUUID(), 0);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_UNIBEAM, BEAM_TO + 4));
        sound(player, Sounds.CHARGE.get(), 1f);
        return true;
    }

    private static boolean lasers(ServerPlayer player) {
        if (!Power.suited(player) || BEAMS.containsKey(player.getUUID())) return false;
        Cut cut = new Cut();
        cut.yaw = player.getYRot();
        CUTS.put(player.getUUID(), cut);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_LASERS, CUT_LENGTH));
        sound(player, Sounds.LASER.get(), 1f);
        return true;
    }

    /** How far round the spin has got, in degrees, at this many ticks into it. */
    public static float spin(float t) {
        float k = Math.max(0, Math.min(1, (t - CUT_FROM) / (CUT_TO - CUT_FROM)));
        return k * k * (3 - 2 * k) * 360;
    }

    /** Both wrist lasers sweep a full circle; each creature is cut once. */
    private static void cut(ServerPlayer p) {
        Cut c = CUTS.get(p.getUUID());
        if (c == null) return;
        c.age++;
        if (c.age > CUT_TO || !p.isAlive() || !Power.isIron(p) || !Power.suited(p) || Webs.cocooned(p)) {
            CUTS.remove(p.getUUID());
            return;
        }
        if (c.age <= CUT_FROM) return;
        if (c.age % 4 == 0) sound(p, Sounds.LASER_CUT.get(), 1f);
        float from = spin(c.age - 1), to = spin(c.age);
        Vec3 middle = p.position().add(0, 1.3, 0);
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().inflate(CUT_REACH, 2, CUT_REACH),
                e -> e != p && e.isAlive() && !e.isSpectator() && !p.isAlliedTo(e) && !c.hit.contains(e.getUUID()))) {
            Vec3 d = e.getBoundingBox().getCenter().subtract(middle);
            if (d.horizontalDistance() > CUT_REACH || e.getBoundingBox().minY > p.getY() + 2.6
                    || e.getBoundingBox().maxY < p.getY() - 0.5 || !p.hasLineOfSight(e)) continue;
            double yaw = Math.toDegrees(Math.atan2(-d.x, d.z));
            // the arms stick out to both sides, so two beams half a turn apart
            for (int side : new int[]{90, -90}) {
                double past = ((yaw - c.yaw - side - from) % 360 + 360) % 360;
                if (past <= to - from + 12 || past >= 348) {
                    c.hit.add(e.getUUID());
                    e.invulnerableTime = 0;
                    e.hurt(p.damageSources().playerAttack(p), 14f);
                    p.serverLevel().sendParticles(ParticleTypes.LAVA, e.getX(), e.getY(0.7), e.getZ(), 4, 0.2, 0.2, 0.2, 0);
                    break;
                }
            }
        }
    }

    /** A hero landing: the slam now, the servos as you stand up. */
    public static void landed(ServerPlayer player) {
        LANDINGS.put(player.getUUID(), 0);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_LAND, LAND_LENGTH));
        sound(player, Sounds.LAND_SLAM.get(), 1f);
        sound(player, Sounds.LAND_BOOM.get(), 1f);
        sound(player, Sounds.SUIT_LOCK.get(), 0.7f);
    }

    private static void landing(ServerPlayer p) {
        Integer t = LANDINGS.get(p.getUUID());
        if (t == null) return;
        if (t == 22) sound(p, Sounds.SERVO.get(), 1f);
        if (t >= LAND_LENGTH) LANDINGS.remove(p.getUUID());
        else LANDINGS.put(p.getUUID(), t + 1);
    }

    /** While the suit is on it protects like a full set of diamond armour. */
    private static void armour(ServerPlayer p) {
        boolean on = Power.isIron(p) && Power.suited(p);
        modifier(p.getAttribute(Attributes.ARMOR), ARMOR, 20, on);
        modifier(p.getAttribute(Attributes.ARMOR_TOUGHNESS), TOUGHNESS, 8, on);
    }

    private static void modifier(AttributeInstance attribute, UUID id, double amount, boolean on) {
        if (attribute == null) return;
        if (on && attribute.getModifier(id) == null) {
            attribute.addTransientModifier(new AttributeModifier(id, "Iron Man suit", amount,
                    AttributeModifier.Operation.ADDITION));
        } else if (!on && attribute.getModifier(id) != null) {
            attribute.removeModifier(id);
        }
    }

    public static void tick(MinecraftServer server) {
        for (Bounce b : BOUNCES) {
            if (b.arrow().isRemoved()) continue;
            b.arrow().setDeltaMovement(b.velocity());
            b.arrow().hasImpulse = true;
        }
        BOUNCES.clear();
        bolts(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            shed(p);
            aiming(p);
            assemble(p);
            beam(p);
            cut(p);
            landing(p);
            armour(p);
            if (Power.flying(p) && p.isInWater()) { // touching water cuts the thrusters
                Power.setFlags(p, Power.flags(p) & ~Power.FLYING);
                Network.sync(p);
                ground(p);
            }
            if (Power.flying(p) && p.isAlive()) {
                if (!p.getAbilities().mayfly) { // or the server kicks you for floating
                    p.getAbilities().mayfly = true;
                    GRANTED.add(p.getUUID());
                }
                p.fallDistance = 0;
            } else if (GRANTED.contains(p.getUUID())) {
                ground(p);
            }
        }
    }

    private static void ground(ServerPlayer p) {
        if (GRANTED.remove(p.getUUID()) && !p.isCreative() && !p.isSpectator()) {
            p.getAbilities().mayfly = false;
            p.getAbilities().flying = false;
        }
    }

    private static void assemble(ServerPlayer p) {
        Integer t = ASSEMBLING.get(p.getUUID());
        if (t == null) return;
        if (!p.isAlive() || !Power.isIron(p)) {
            stop(p);
            return;
        }
        for (int i = 0; i < ARRIVE.length; i++) {
            if (t == LEAVE[i]) sound(p, Sounds.SUIT_FLY.get(), 0.9f + i * 0.05f);
            if (t == ARRIVE[i]) {
                sound(p, Sounds.SUIT_LOCK.get(), 0.9f + i * 0.06f);
                sound(p, Sounds.SUIT_CLANK.get(), 0.9f + i * 0.06f);
            }
        }
        if (t >= DONE) {
            ASSEMBLING.remove(p.getUUID());
            Power.setFlags(p, Power.flags(p) & ~(Power.SUIT_OFF | Power.SUMMONING | Power.MASK_OFF));
            Network.sync(p);
            sound(p, Sounds.SUIT_ON.get(), 1f);
            return;
        }
        ASSEMBLING.put(p.getUUID(), t + 1);
    }

    private static void beam(ServerPlayer p) {
        Integer t = BEAMS.get(p.getUUID());
        if (t == null) return;
        if (t >= BEAM_TO || !p.isAlive() || !Power.isIron(p) || !Power.suited(p) || Webs.cocooned(p)) {
            BEAMS.remove(p.getUUID());
            return;
        }
        BEAMS.put(p.getUUID(), t + 1);
        if (t < BEAM_FROM) return;
        if (t == BEAM_FROM) sound(p, Sounds.BEAM.get(), 1f);
        Vec3 start = p.getEyePosition();
        HitResult wall = p.pick(40, 1f, false);
        Vec3 end = wall.getType() == HitResult.Type.MISS ? start.add(p.getLookAngle().scale(40)) : wall.getLocation();
        ServerLevel level = p.serverLevel();
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, end.x, end.y, end.z, 4, 0.2, 0.2, 0.2, 0.2);
        if ((t - BEAM_FROM) % 5 != 0) return;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1),
                e -> e != p && e.isAlive() && !e.isSpectator() && !p.isAlliedTo(e))) {
            AABB box = e.getBoundingBox().inflate(0.5);
            if (box.contains(start) || box.clip(start, end).isPresent()) {
                e.invulnerableTime = 0;
                e.hurt(p.damageSources().playerAttack(p), 5f);
            }
        }
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        player.serverLevel().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1f, pitch);
    }
}
