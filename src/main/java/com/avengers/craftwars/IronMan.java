package com.avengers.craftwars;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Server side of Iron Man: calling the suit, flight permission, and the three weapons. */
public final class IronMan {
    /** Suit pieces in order: right arm, left arm, right leg, left leg, chest, helmet. */
    public static final int[] LEAVE = {8, 26, 42, 52, 66, 84}, ARRIVE = {30, 48, 62, 72, 88, 104};
    public static final int DONE = 106, BEAM_FROM = 18, BEAM_TO = 48;

    private static final Map<UUID, Integer> ASSEMBLING = new HashMap<>(); // ticks since the call
    private static final Map<UUID, Integer> BEAMS = new HashMap<>();
    private static final Set<UUID> GRANTED = new HashSet<>(); // players we allowed to float
    private static final List<Missile> MISSILES = new ArrayList<>();

    private static final class Missile {
        ServerPlayer owner;
        ServerLevel level;
        Vec3 at, velocity;
        LivingEntity target;
        int age;
    }

    public static void reset() {
        ASSEMBLING.clear();
        BEAMS.clear();
        GRANTED.clear();
        MISSILES.clear();
    }

    /** Cancels flight, assembly and lasers, for power swaps, deaths and logins. */
    public static void stop(ServerPlayer player) {
        ASSEMBLING.remove(player.getUUID());
        BEAMS.remove(player.getUUID());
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
            case MISSILES -> missiles(player);
            default -> false;
        };
    }

    private static boolean call(ServerPlayer player) {
        if (Power.suited(player) || ASSEMBLING.containsKey(player.getUUID())) return false;
        ASSEMBLING.put(player.getUUID(), 0);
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
        Power.setFlags(player, (Power.flags(player) | Power.SUIT_OFF) & ~(Power.FLYING | Power.MASK_OFF));
        Network.sync(player);
        ground(player);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_SUIT_DOWN, 40));
        sound(player, Sounds.SUIT_FLY.get(), 0.8f);
    }

    private static boolean fly(ServerPlayer player) {
        if (!Power.suited(player)) return false;
        Power.setFlags(player, Power.flags(player) ^ Power.FLYING);
        Network.sync(player);
        if (Power.flying(player)) sound(player, Sounds.THRUST.get(), 1f);
        else ground(player);
        return true;
    }

    private static boolean blast(ServerPlayer player) {
        if (!Power.suited(player) || BEAMS.containsKey(player.getUUID())) return false;
        boolean right = (player.server.getTickCount() / Ability.BLASTER.cooldown) % 2 == 0;
        LivingEntity hit = Abilities.aim(player, 40);
        Vec3 to;
        if (hit != null) {
            to = hit.getBoundingBox().getCenter();
            hit.invulnerableTime = 0;
            hit.hurt(player.damageSources().playerAttack(player), 4f);
        } else {
            to = player.pick(40, 1f, false).getLocation();
        }
        player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z, 5, 0.1, 0.1, 0.1, 0.1);
        Network.around(player, new Network.Anim(player.getId(), right ? Abilities.ANIM_BLAST_R : Abilities.ANIM_BLAST_L, 9));
        Network.around(player, new Network.Blast(player.getId(), to, right));
        sound(player, Sounds.BLAST.get(), 0.95f + player.getRandom().nextFloat() * 0.1f);
        return true;
    }

    private static boolean unibeam(ServerPlayer player) {
        if (!Power.suited(player)) return false;
        BEAMS.put(player.getUUID(), 0);
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_UNIBEAM, BEAM_TO + 4));
        sound(player, Sounds.CHARGE.get(), 1f);
        return true;
    }

    private static boolean missiles(ServerPlayer player) {
        if (!Power.suited(player)) return false;
        Vec3 look = player.getLookAngle();
        Vec3 side = Vec3.directionFromRotation(0, player.getYRot() + 90);
        // everything roughly in front of you is a target, nearest to the crosshair first
        List<LivingEntity> targets = new ArrayList<>(player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(30), e -> e != player && e.isAlive() && !e.isSpectator()
                        && !player.isAlliedTo(e) && player.hasLineOfSight(e) && facing(player, e) > 0.8));
        targets.sort(Comparator.comparingDouble(e -> -facing(player, e)));
        for (int i = 0; i < 6; i++) {
            Missile m = new Missile();
            m.owner = player;
            m.level = player.serverLevel();
            double s = (i % 2 == 0 ? 1 : -1);
            m.at = player.getEyePosition().add(side.scale(s * 0.4)).add(0, -0.15, 0);
            m.velocity = look.scale(0.4).add(side.scale(s * (0.2 + 0.08 * (i / 2)))).add(0, 0.35 - 0.06 * (i / 2), 0);
            m.target = targets.isEmpty() ? null : targets.get(i % targets.size());
            MISSILES.add(m);
        }
        sound(player, Sounds.MISSILE.get(), 1f);
        return true;
    }

    private static double facing(ServerPlayer player, LivingEntity e) {
        return player.getLookAngle().dot(e.getBoundingBox().getCenter().subtract(player.getEyePosition()).normalize());
    }

    public static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            assemble(p);
            beam(p);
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
        MISSILES.removeIf(IronMan::step);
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
            if (t == ARRIVE[i]) sound(p, Sounds.SUIT_LOCK.get(), 0.9f + i * 0.06f);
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

    private static boolean step(Missile m) {
        if (m.owner.hasDisconnected() || m.owner.level() != m.level) return true;
        m.age++;
        if (m.target != null && m.target.isAlive() && m.age > 5) {
            Vec3 want = m.target.getBoundingBox().getCenter().subtract(m.at).normalize();
            m.velocity = m.velocity.scale(0.75).add(want.scale(0.4));
        } else if (m.age > 5) {
            m.velocity = m.velocity.add(m.velocity.normalize().scale(0.15));
        }
        if (m.velocity.length() > 1.3) m.velocity = m.velocity.normalize().scale(1.3);
        Vec3 next = m.at.add(m.velocity);
        HitResult hit = m.level.clip(new ClipContext(m.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, m.owner));
        boolean blocked = hit.getType() != HitResult.Type.MISS;
        boolean reached = m.target != null && m.target.isAlive() && m.age > 5
                && m.target.getBoundingBox().inflate(0.6).clip(m.at, next).isPresent();
        Vec3 to = blocked ? hit.getLocation() : next;
        for (int i = 0; i < 3 && m.age > 3; i++) {
            Vec3 p = m.at.lerp(to, i / 3.0);
            m.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            if (i == 0) m.level.sendParticles(ParticleTypes.SMOKE, p.x, p.y, p.z, 1, 0.02, 0.02, 0.02, 0);
        }
        m.at = reached ? m.target.getBoundingBox().getCenter() : to;
        if (!blocked && !reached && m.age < 50) return false;
        explode(m);
        return true;
    }

    /** A small blast that hurts creatures but never breaks blocks. */
    private static void explode(Missile m) {
        m.level.sendParticles(ParticleTypes.EXPLOSION, m.at.x, m.at.y, m.at.z, 1, 0, 0, 0, 0);
        m.level.playSound(null, m.at.x, m.at.y, m.at.z, Sounds.BOOM.get(), SoundSource.PLAYERS, 1f, 1.2f);
        for (LivingEntity e : m.level.getEntitiesOfClass(LivingEntity.class, new AABB(m.at, m.at).inflate(2),
                e -> e != m.owner && e.isAlive() && !e.isSpectator() && !m.owner.isAlliedTo(e))) {
            e.invulnerableTime = 0;
            e.hurt(m.owner.damageSources().explosion(m.owner, m.owner), 6f);
        }
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        player.serverLevel().playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1f, pitch);
    }
}
