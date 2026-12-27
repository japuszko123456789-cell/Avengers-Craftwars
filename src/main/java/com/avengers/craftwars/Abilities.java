package com.avengers.craftwars;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server side of the abilities. Cooldowns are checked here too. */
public final class Abilities {
    private static final Map<String, Long> READY_AT = new HashMap<>();

    public static void use(ServerPlayer player, int id) {
        if (!Power.has(player) || player.isSpectator() || id < 0 || id >= Ability.values().length) return;
        Ability ability = Ability.values()[id];
        if (ability == Ability.SWING || ability == Ability.ZIP) {
            sound(player);
            return;
        }
        String key = player.getUUID() + ":" + id;
        long now = player.server.getTickCount();
        Long ready = READY_AT.get(key);
        // ready - now can only exceed the cooldown if the server restarted
        if (ready != null && now < ready - 2 && ready - now <= ability.cooldown) return;
        READY_AT.put(key, now + ability.cooldown);

        sound(player);
        double range = ability == Ability.SHOT ? 24 : 16;
        LivingEntity target = aim(player, range);
        Vec3 from = player.getEyePosition().add(0, -0.3, 0);
        Vec3 to = target != null ? target.getBoundingBox().getCenter()
                : from.add(player.getLookAngle().scale(range));
        web(player.serverLevel(), from, to);
        if (target == null) return;

        if (ability == Ability.SHOT) {
            target.hurt(player.damageSources().playerAttack(player), 4f);
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 4));
        } else {
            target.hurt(player.damageSources().playerAttack(player), 8f);
            Vec3 pull = player.position().subtract(target.position());
            target.setDeltaMovement(pull.scale(0.18).add(0, 0.45, 0));
            target.hurtMarked = true;
            player.serverLevel().sendParticles(ParticleTypes.CRIT, to.x, to.y, to.z, 20, 0.3, 0.3, 0.3, 0.4);
        }
    }

    private static LivingEntity aim(ServerPlayer player, double range) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(range));
        HitResult wall = player.pick(range, 1f, false);
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        AABB area = new AABB(start, end).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player.level(), player, start, end, area,
                (Entity e) -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator()
                        && !player.isAlliedTo(e));
        return hit == null ? null : (LivingEntity) hit.getEntity();
    }

    private static void web(ServerLevel level, Vec3 from, Vec3 to) {
        Vec3 step = to.subtract(from);
        int count = (int) (step.length() * 3);
        for (int i = 1; i <= count; i++) {
            Vec3 p = from.add(step.scale(i / (double) count));
            level.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    private static void sound(ServerPlayer player) {
        player.level().playSound(null, player.blockPosition(), SoundEvents.FISHING_BOBBER_THROW,
                SoundSource.PLAYERS, 1f, 1.4f);
    }
}
