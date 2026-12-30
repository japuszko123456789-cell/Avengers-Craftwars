package com.avengers.craftwars.roster;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** Runs abilities on the server, for players and bosses alike. */
public final class Casting {
    private static final List<Cast> CASTS = new ArrayList<>();
    private static final List<Shot> SHOTS = new ArrayList<>();
    private static final List<Zone> ZONES = new ArrayList<>();

    private static final class Cast {
        LivingEntity caster, held;
        CharacterDef.Skill skill;
        List<LivingEntity> targets;
        float damage, startHealth, windupScale, breakScale;
        int age, windup, length;
    }

    private static final class Shot {
        LivingEntity owner;
        CharacterDef.Skill skill;
        Vec3 at, velocity;
        float damage;
        double travelled;
    }

    private static final class Zone {
        LivingEntity owner;
        CharacterDef.Skill skill;
        ServerLevel level;
        Vec3 at;
        float damage;
        int left;
    }

    static void reset() {
        CASTS.clear();
        SHOTS.clear();
        ZONES.clear();
    }

    static boolean busy(LivingEntity caster) {
        for (Cast c : CASTS) if (c.caster == caster) return true;
        return false;
    }

    static void stop(LivingEntity caster) {
        CASTS.removeIf(c -> c.caster == caster);
        SHOTS.removeIf(s -> s.owner == caster);
        ZONES.removeIf(z -> z.owner == caster);
    }

    /** True if the two are on the same side, so abilities pass them by. */
    static boolean friendly(LivingEntity a, LivingEntity b) {
        if (a == b) return true;
        UUID ownerA = a instanceof RosterEntity r ? r.owner() : null, ownerB = b instanceof RosterEntity r ? r.owner() : null;
        if (b.getUUID().equals(ownerA) || a.getUUID().equals(ownerB)) return true;
        if (ownerA != null && ownerA.equals(ownerB)) return true;
        // bosses and their minions never fight other bosses or minions that have no player owner
        if (a instanceof RosterEntity x && b instanceof RosterEntity y) return x.hostileSide() && y.hostileSide();
        return false;
    }

    static boolean canHit(LivingEntity caster, LivingEntity e) {
        return e.isAlive() && !e.isSpectator() && !friendly(caster, e)
                && !(e instanceof Player p && p.isCreative());
    }

    /**
     * Starts an ability. targets may be empty (a player's aim is used instead). The multipliers come from the
     * boss difficulty and are all 1 for players.
     */
    static void start(LivingEntity caster, CharacterDef.Skill skill, List<LivingEntity> targets,
                      float damageScale, float windupScale, float breakScale) {
        Cast c = new Cast();
        c.caster = caster;
        c.skill = skill;
        c.targets = targets;
        c.damage = skill.damage * damageScale;
        c.breakScale = breakScale;
        c.windup = Math.round(skill.windup * windupScale);
        c.length = c.windup + Math.max(1, skill.length - skill.windup);
        c.startHealth = caster.getHealth();
        CASTS.add(c);
        if (caster instanceof RosterEntity r) r.play(skill.anim);
        else if (caster instanceof ServerPlayer p) RosterNet.anim(p, skill.anim);
        sound(caster, skill.sound, SoundEvents.EVOKER_PREPARE_ATTACK);
    }

    static void tick() {
        for (Iterator<Cast> it = new ArrayList<>(CASTS).iterator(); it.hasNext(); ) {
            Cast c = it.next();
            if (!c.caster.isAlive() || c.caster.isRemoved()) {
                CASTS.remove(c);
                continue;
            }
            if (c.age < c.windup) warn(c);
            if (c.age == c.windup) fire(c);
            if (c.age >= c.windup) sustain(c);
            if (++c.age > c.length) CASTS.remove(c);
        }
        tickShots();
        tickZones();
    }

    private static void warn(Cast c) {
        if (c.age % 3 != 0) return;
        ServerLevel level = (ServerLevel) c.caster.level();
        Vec3 p = c.caster.position().add(0, c.caster.getBbHeight() * 0.7, 0);
        level.sendParticles(particle(c.skill), p.x, p.y, p.z, c.skill.ultimate ? 14 : 4,
                c.caster.getBbWidth(), 0.4, c.caster.getBbWidth(), 0.02);
    }

    private static List<LivingEntity> around(LivingEntity caster, Vec3 at, double radius) {
        return caster.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius),
                e -> canHit(caster, e) && e.position().add(0, e.getBbHeight() / 2, 0).distanceTo(at) <= radius + 0.5);
    }

    /** Where the caster is pointing: at its first target if it has one, else where it looks. */
    private static Vec3 aim(Cast c) {
        Vec3 eye = c.caster.getEyePosition();
        if (!c.targets.isEmpty() && c.targets.get(0).isAlive()) {
            LivingEntity t = c.targets.get(0);
            return t.position().add(0, t.getBbHeight() * 0.6, 0).subtract(eye).normalize();
        }
        return c.caster.getLookAngle();
    }

    private static LivingEntity inSight(LivingEntity caster, Vec3 dir, double range) {
        Vec3 eye = caster.getEyePosition(), end = eye.add(dir.scale(range));
        LivingEntity best = null;
        double near = Double.MAX_VALUE;
        for (LivingEntity e : caster.level().getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1),
                e -> canHit(caster, e))) {
            if (e.getBoundingBox().inflate(0.4).clip(eye, end).isEmpty() || !caster.hasLineOfSight(e)) continue;
            double d = e.distanceToSqr(caster);
            if (d < near) {
                near = d;
                best = e;
            }
        }
        return best;
    }

    private static DamageSource source(LivingEntity caster) {
        return caster instanceof Player p ? caster.damageSources().playerAttack(p)
                : caster.damageSources().mobAttack(caster);
    }

    private static void hit(LivingEntity caster, LivingEntity e, float damage, CharacterDef.Skill s, Vec3 from) {
        e.invulnerableTime = 0;
        if (!e.hurt(source(caster), damage)) return;
        Vec3 push = e.position().subtract(from).multiply(1, 0, 1);
        push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(s.knockback);
        e.setDeltaMovement(e.getDeltaMovement().add(push.x, s.lift, push.z));
        e.hurtMarked = true;
    }

    private static void fire(Cast c) {
        LivingEntity caster = c.caster;
        CharacterDef.Skill s = c.skill;
        ServerLevel level = (ServerLevel) caster.level();
        sound(caster, s.sound, SoundEvents.PLAYER_ATTACK_STRONG);
        switch (s.type) {
            case MELEE -> {
                Vec3 ahead = aim(c);
                for (LivingEntity e : around(caster, caster.position().add(0, 1, 0), s.range)) {
                    Vec3 to = e.position().subtract(caster.position()).multiply(1, 0, 1).normalize();
                    if (to.dot(ahead.multiply(1, 0, 1).normalize()) > 0.3) hit(caster, e, c.damage, s, caster.position());
                }
                Vec3 p = caster.getEyePosition().add(ahead.scale(1.5));
                level.sendParticles(ParticleTypes.SWEEP_ATTACK, p.x, p.y - 0.4, p.z, 3, 0.5, 0.2, 0.5, 0);
            }
            case AREA -> {
                for (LivingEntity e : around(caster, caster.position(), s.radius)) {
                    hit(caster, e, c.damage, s, caster.position());
                }
                ring(level, caster.position(), s.radius, particle(s), 60);
                level.sendParticles(ParticleTypes.EXPLOSION, caster.getX(), caster.getY() + 0.3, caster.getZ(),
                        6, s.radius / 2, 0.2, s.radius / 2, 0);
            }
            case PROJECTILE -> {
                Vec3 dir = aim(c);
                for (int i = 0; i < s.count; i++) {
                    float spread = s.count == 1 ? 0 : (i - (s.count - 1) / 2f) * 0.16f;
                    Shot shot = new Shot();
                    shot.owner = caster;
                    shot.skill = s;
                    shot.damage = c.damage;
                    shot.at = caster.getEyePosition().add(dir.scale(0.6)).add(0, -0.2, 0);
                    shot.velocity = dir.yRot(spread).scale(s.speed);
                    SHOTS.add(shot);
                }
            }
            case ZONES -> {
                List<LivingEntity> marked = new ArrayList<>(c.targets);
                if (marked.isEmpty()) marked = around(caster, caster.position(), s.range);
                for (int i = 0; i < Math.max(s.count, marked.size()); i++) {
                    Zone z = new Zone();
                    z.owner = caster;
                    z.skill = s;
                    z.level = level;
                    z.damage = c.damage;
                    z.left = s.duration;
                    Vec3 base = i < marked.size() ? marked.get(i).position() : caster.position().add(
                            (caster.getRandom().nextDouble() - 0.5) * s.range * 2, 0,
                            (caster.getRandom().nextDouble() - 0.5) * s.range * 2);
                    z.at = base;
                    ZONES.add(z);
                }
            }
            case SUMMON -> summon(c, level);
            case TELEPORT -> {
                Vec3 dest;
                if (!c.targets.isEmpty()) {
                    LivingEntity t = c.targets.get(0);
                    dest = t.position().subtract(Vec3.directionFromRotation(0, t.getYRot()).scale(2));
                } else {
                    Vec3 end = caster.getEyePosition().add(caster.getLookAngle().scale(s.range));
                    HitResult wall = level.clip(new ClipContext(caster.getEyePosition(), end,
                            ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
                    dest = landing(caster, wall);
                }
                level.sendParticles(ParticleTypes.PORTAL, caster.getX(), caster.getY() + 1, caster.getZ(), 40, 0.3, 0.8, 0.3, 0.3);
                if (level.noCollision(caster, caster.getBoundingBox().move(dest.subtract(caster.position())))) {
                    caster.teleportTo(dest.x, dest.y, dest.z);
                }
                level.sendParticles(ParticleTypes.PORTAL, caster.getX(), caster.getY() + 1, caster.getZ(), 40, 0.3, 0.8, 0.3, 0.3);
            }
            case DASH -> {
                Vec3 dir = aim(c).multiply(1, 0, 1).normalize();
                caster.setDeltaMovement(dir.x * s.speed * 1.5, 0.25, dir.z * s.speed * 1.5);
                caster.hurtMarked = true;
            }
            case GRAB -> {
                c.held = !c.targets.isEmpty() ? c.targets.get(0) : inSight(caster, aim(c), s.range);
                if (c.held != null && (!canHit(caster, c.held) || c.held.distanceTo(caster) > s.range + 4)) c.held = null;
                c.length = c.windup + s.duration;
                c.startHealth = caster.getHealth();
            }
            case BUFF -> {
                caster.heal(s.damage);
                caster.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, s.duration, 1));
                level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, caster.getX(), caster.getY() + 1, caster.getZ(),
                        30, 0.4, 0.8, 0.4, 0.2);
            }
            case BEAM, FLIGHT -> {
            }
        }
    }

    /** A spot with room to stand, at or just short of what the caster is pointing at. */
    private static Vec3 landing(LivingEntity caster, HitResult hit) {
        Vec3 end = hit.getLocation(), back = caster.getLookAngle().scale(-1);
        for (double step = 0; step <= 3; step += 0.5) {
            Vec3 p = end.add(back.scale(step));
            for (double up : new double[]{0, -1, 0.5, 1}) {
                Vec3 spot = p.add(0, up, 0);
                if (caster.level().noCollision(caster, caster.getBoundingBox().move(spot.subtract(caster.position())))) {
                    return spot;
                }
            }
        }
        return caster.position();
    }

    private static void sustain(Cast c) {
        LivingEntity caster = c.caster;
        CharacterDef.Skill s = c.skill;
        ServerLevel level = (ServerLevel) caster.level();
        if (s.type == AbilityType.BEAM) {
            Vec3 eye = caster.getEyePosition(), end = eye.add(aim(c).scale(s.range));
            HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
            end = wall.getLocation();
            double length = end.distanceTo(eye);
            Vec3 dir = end.subtract(eye).normalize();
            for (double d = 1; d < length; d += 0.5) {
                Vec3 p = eye.add(dir.scale(d));
                level.sendParticles(particle(s), p.x, p.y - 0.25, p.z, 1, 0.02, 0.02, 0.02, 0);
            }
            if ((c.age - c.windup) % 5 != 0) return;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1),
                    e -> canHit(caster, e))) {
                if (e.getBoundingBox().inflate(0.4).clip(eye, end).isPresent()) hit(caster, e, c.damage, s, eye);
            }
        } else if (s.type == AbilityType.DASH && c.age - c.windup < 8) {
            for (LivingEntity e : around(caster, caster.position().add(0, 1, 0), 1.6)) {
                if (e.invulnerableTime <= 10) hit(caster, e, c.damage, s, caster.position());
            }
        } else if (s.type == AbilityType.GRAB && c.held != null) {
            // enough damage to the caster breaks the hold
            if (c.startHealth - caster.getHealth() >= s.breakDamage * c.breakScale || !c.held.isAlive()) {
                level.playSound(null, caster.blockPosition(), SoundEvents.SHIELD_BREAK, SoundSource.HOSTILE, 1.5f, 0.8f);
                c.held = null;
                c.age = c.length;
                return;
            }
            if (c.age < c.length) {
                Vec3 ahead = aim(c).multiply(1, 0, 1).normalize();
                Vec3 spot = caster.position().add(ahead.scale(3)).add(0, 2.2, 0);
                c.held.setDeltaMovement(spot.subtract(c.held.position()).scale(0.3));
                c.held.fallDistance = 0;
                c.held.hurtMarked = true;
                level.sendParticles(particle(s), c.held.getX(), c.held.getY() + 1, c.held.getZ(), 3, 0.3, 0.5, 0.3, 0);
            } else { // throw
                c.targets = new ArrayList<>(List.of(c.held));
                Vec3 ahead = caster.getLookAngle().multiply(1, 0, 1).normalize();
                c.held.invulnerableTime = 0;
                c.held.hurt(source(caster), c.damage);
                c.held.setDeltaMovement(ahead.scale(s.knockback * 2).add(0, 0.6, 0));
                c.held.hurtMarked = true;
            }
        }
    }

    private static void summon(Cast c, ServerLevel level) {
        ResourceLocation id = ResourceLocation.tryParse(c.skill.summon);
        CharacterDef def = Roster.get(id);
        if (def == null) return;
        LivingEntity caster = c.caster;
        UUID owner = caster.getUUID();
        int max = caster instanceof RosterEntity r ? r.difficulty().minions : 4;
        int alive = level.getEntitiesOfClass(RosterEntity.class, caster.getBoundingBox().inflate(48),
                e -> e.isAlive() && owner.equals(e.owner())).size();
        for (int i = 0; i < c.skill.count && alive < max; i++, alive++) {
            RosterEntity minion = RosterMod.ENTITY.get().create(level);
            if (minion == null) return;
            double angle = caster.getRandom().nextDouble() * Math.PI * 2;
            minion.moveTo(caster.getX() + Math.cos(angle) * 2.5, caster.getY(), caster.getZ() + Math.sin(angle) * 2.5,
                    caster.getYRot(), 0);
            minion.setupMinion(def, owner, caster instanceof RosterEntity r ? r.difficulty() : Difficulty.SQUAD);
            level.addFreshEntity(minion);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, minion.getX(), minion.getY() + 0.5, minion.getZ(),
                    20, 0.3, 0.5, 0.3, 0.02);
        }
    }

    private static void tickShots() {
        for (Iterator<Shot> it = SHOTS.iterator(); it.hasNext(); ) {
            Shot s = it.next();
            if (s.owner.isRemoved()) {
                it.remove();
                continue;
            }
            ServerLevel level = (ServerLevel) s.owner.level();
            Vec3 next = s.at.add(s.velocity);
            HitResult wall = level.clip(new ClipContext(s.at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, s.owner));
            Vec3 end = wall.getType() == HitResult.Type.MISS ? next : wall.getLocation();
            LivingEntity struck = null;
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(s.at, end).inflate(1),
                    e -> canHit(s.owner, e))) {
                if (e.getBoundingBox().inflate(0.35).clip(s.at, end).isPresent()) struck = e;
            }
            for (int i = 0; i < 4; i++) {
                Vec3 p = s.at.lerp(end, i / 4.0);
                level.sendParticles(particle(s.skill), p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0);
            }
            s.travelled += s.velocity.length();
            s.at = next;
            if (struck != null) hit(s.owner, struck, s.damage, s.skill, end.subtract(s.velocity));
            if (struck != null || wall.getType() != HitResult.Type.MISS || s.travelled > s.skill.range) it.remove();
        }
    }

    private static void tickZones() {
        for (Iterator<Zone> it = ZONES.iterator(); it.hasNext(); ) {
            Zone z = it.next();
            if (z.owner.isRemoved() || !z.owner.isAlive()) {
                it.remove();
                continue;
            }
            if (z.left % 4 == 0) ring(z.level, z.at, z.skill.radius, particle(z.skill), 24);
            if (--z.left > 0) continue;
            for (LivingEntity e : around(z.owner, z.at.add(0, 1, 0), z.skill.radius)) hit(z.owner, e, z.damage, z.skill, z.at);
            z.level.sendParticles(ParticleTypes.EXPLOSION, z.at.x, z.at.y + 0.5, z.at.z, 3, z.skill.radius / 3, 0.3, z.skill.radius / 3, 0);
            z.level.sendParticles(particle(z.skill), z.at.x, z.at.y + 1, z.at.z, 30, 0.4, 1.2, 0.4, 0.05);
            z.level.playSound(null, z.at.x, z.at.y, z.at.z, SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 0.8f, 1.3f);
            if (z.skill.lightning) { // for show only: no fire, the damage is the ability's own
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(z.level);
                if (bolt != null) {
                    bolt.moveTo(z.at);
                    bolt.setVisualOnly(true);
                    z.level.addFreshEntity(bolt);
                }
            }
            it.remove();
        }
    }

    private static void ring(ServerLevel level, Vec3 at, double radius, ParticleOptions particle, int points) {
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points;
            level.sendParticles(particle, at.x + Math.cos(a) * radius, at.y + 0.15, at.z + Math.sin(a) * radius, 1, 0, 0, 0, 0);
        }
    }

    private static ParticleOptions particle(CharacterDef.Skill s) {
        ResourceLocation id = ResourceLocation.tryParse(s.particle);
        return id != null && ForgeRegistries.PARTICLE_TYPES.getValue(id) instanceof SimpleParticleType p
                ? p : ParticleTypes.CRIT;
    }

    private static void sound(LivingEntity caster, String name, SoundEvent otherwise) {
        ResourceLocation id = name.isEmpty() ? null : ResourceLocation.tryParse(name);
        SoundEvent sound = id == null ? otherwise : SoundEvent.createVariableRangeEvent(id);
        caster.level().playSound(null, caster.blockPosition(), sound, SoundSource.HOSTILE, 1.2f, 1f);
    }
}
