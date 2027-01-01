package com.avengers.craftwars;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Server side of the abilities. */
public final class Abilities {
    public static final int ANIM_SHOT = 1, ANIM_COCOON = 2, ANIM_BARRIER = 3, ANIM_DODGE = 4, ANIM_ROLL = 5;
    public static final int ANIM_BLAST_R = 6, ANIM_BLAST_L = 7, ANIM_SUIT_UP = 8, ANIM_SUIT_DOWN = 9,
            ANIM_UNIBEAM = 10, ANIM_LAND = 11, ANIM_LASERS = 12;

    public static final int NEEDED = 7;
    private static final Map<String, Long> READY_AT = new HashMap<>();
    private record Point(ServerPlayer player, Vec3 at, net.minecraft.core.BlockPos block, long until) {}

    private static final Map<UUID, Point> FIRST_POINT = new HashMap<>();
    private static final List<Volley> VOLLEYS = new ArrayList<>();

    private static final class Volley {
        ServerPlayer player;
        LivingEntity target; // only for the cocoon
        boolean cocoon;
        int shots, age, hits;
    }

    public static void reset() {
        READY_AT.clear();
        FIRST_POINT.clear();
        VOLLEYS.clear();
    }

    public static void use(ServerPlayer player, int id) {
        if (!Power.has(player) || player.isSpectator() || !player.isAlive() || Webs.cocooned(player)) return;
        if (id < 0 || id >= Ability.values().length) return;
        Ability ability = Ability.values()[id];
        if (!Arrays.asList(Power.hero(player).loadout(Power.suited(player))).contains(ability)) return;
        String key = player.getUUID() + ":" + id;
        long now = player.server.getTickCount();
        Long ready = READY_AT.get(key);
        if (ready != null && now < ready) {
            Network.to(player, new Network.Cooldown(id, (int) (ready - now)));
            return;
        }
        boolean used = switch (ability) {
            case BARRIER -> barrier(player);
            case SHOT -> volley(player, null, false);
            case COCOON -> cocoon(player);
            case CALL, FLIGHT, BLASTER, UNIBEAM, LASERS -> IronMan.use(player, ability);
            case TIME, SHIELD, BANDS, PORTAL -> Strange.use(player, ability);
            case SMASH, CLAP, LEAP, THROW -> Hulk.use(player, ability);
            case VINE, BARKDOME, FIREFLIES, ROOTS -> Groot.use(player, ability);
            default -> false;
        };
        if (used) {
            READY_AT.put(key, now + ability.cooldown);
            Network.to(player, new Network.Cooldown(id, ability.cooldown));
        }
    }

    static void cooldown(ServerPlayer player, Ability ability, int ticks) {
        READY_AT.put(player.getUUID() + ":" + ability.ordinal(), (long) player.server.getTickCount() + ticks);
        Network.to(player, new Network.Cooldown(ability.ordinal(), ticks));
    }

    private static void say(ServerPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }

    private static boolean barrier(ServerPlayer player) {
        HitResult hit = player.pick(24, 1f, false);
        if (!(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) {
            say(player, "Aim at a block");
            return false;
        }
        Vec3 point = block.getLocation();
        Network.around(player, new Network.Shot(player.getId(), point, true));
        Network.around(player, new Network.Anim(player.getId(), ANIM_BARRIER, 8));
        sound(player, Sounds.THWIP.get(), 1.1f);
        Point pending = FIRST_POINT.remove(player.getUUID());
        Vec3 first = pending == null ? null : pending.at();
        if (first == null || first.distanceTo(point) < 1) {
            FIRST_POINT.put(player.getUUID(), new Point(player, point, block.getBlockPos(), player.server.getTickCount() + 300));
            Network.around(player, new Network.Tether(player.getUUID(), true, point));
            say(player, "Web attached. Aim at a second block and press again");
            return false;
        }
        Network.around(player, new Network.Tether(player.getUUID(), false, point));
        if (first.distanceTo(point) > 16) {
            say(player, "Too far apart (16 blocks max)");
            return false;
        }
        Vec3 along = point.subtract(first).normalize();
        Vec3 up = new Vec3(0, 1, 0);
        // A near-vertical web gets its width sideways to where you are looking
        if (Math.abs(along.y) > 0.8) up = Vec3.directionFromRotation(0, player.getYRot() + 90);
        Vec3 side = up.subtract(along.scale(up.dot(along))).normalize();
        Webs.addBarrier(player, first, point, side);
        say(player, "Web barrier " + Webs.count(player) + "/5");
        return true;
    }

    private static boolean volley(ServerPlayer player, LivingEntity target, boolean cocoon) {
        Volley v = new Volley();
        v.player = player;
        v.target = target;
        v.cocoon = cocoon;
        v.shots = cocoon ? 10 : 4;
        VOLLEYS.add(v);
        Network.around(player, new Network.Anim(player.getId(), cocoon ? ANIM_COCOON : ANIM_SHOT,
                cocoon ? 40 : 20));
        return true;
    }

    private static boolean cocoon(ServerPlayer player) {
        LivingEntity target = aim(player, 20);
        if (target == null) {
            say(player, "Aim at a target");
            return false;
        }
        if (target.getBbWidth() > 1.45f || target.getBbHeight() > 2.75f) {
            say(player, "Too big to cocoon! (iron golem size is the limit)");
            return false;
        }
        Network.around(target, new Network.Wrap(target.getId(), 0));
        return volley(player, target, true);
    }

    public static void tick() {
        // A one-ended web snaps if you wait too long or walk too far
        FIRST_POINT.values().removeIf(f -> {
            ServerPlayer p = f.player();
            boolean snap = p.hasDisconnected() || !p.isAlive() || !Power.isSpider(p) || Webs.cocooned(p)
                    || p.server.getTickCount() > f.until() || p.position().distanceTo(f.at()) > 18
                    || p.level().isEmptyBlock(f.block());
            if (snap) Network.around(p, new Network.Tether(p.getUUID(), false, f.at()));
            return snap;
        });
        Iterator<Volley> it = VOLLEYS.iterator();
        while (it.hasNext()) {
            Volley v = it.next();
            ServerPlayer p = v.player;
            int gap = 4;
            if (p.hasDisconnected() || !p.isAlive() || !Power.isSpider(p)
                    || (v.cocoon && (!v.target.isAlive() || v.target.level() != p.level()))) {
                it.remove();
                continue;
            }
            if (v.age++ % gap != 0) continue;
            boolean right = v.shots % 2 == 0;
            // cocoon webs only land while you keep your aim on the target
            LivingEntity hit = v.cocoon ? (onTarget(p, v.target) ? v.target : null) : aim(p, 24);
            Vec3 to;
            if (hit != null) {
                AABB box = hit.getBoundingBox();
                to = new Vec3(box.minX + p.getRandom().nextDouble() * box.getXsize(),
                        box.minY + p.getRandom().nextDouble() * box.getYsize(),
                        box.minZ + p.getRandom().nextDouble() * box.getZsize());
                if (v.cocoon) {
                    Network.around(hit, new Network.Wrap(hit.getId(), ++v.hits));
                    sound(p, Sounds.STICK.get(), 0.9f + v.hits * 0.04f); // rises as it fills
                } else {
                    hit.invulnerableTime = 0;
                    hit.hurt(p.damageSources().playerAttack(p), 2f);
                    hit.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 3));
                    Webs.web(hit, 80, false);
                }
            } else {
                to = p.pick(24, 1f, false).getLocation();
            }
            Network.around(p, new Network.Shot(p.getId(), to, right));
            sound(p, Sounds.THWIP.get(), 0.95f + p.getRandom().nextFloat() * 0.3f);
            --v.shots;
            if (v.cocoon && v.hits >= NEEDED) {
                Webs.web(v.target, 1200, true);
                sound(p, Sounds.COCOON.get(), 1f);
                it.remove();
            } else if (v.shots == 0) {
                if (v.cocoon) { // failed: you only wait 10 seconds to try again
                    say(p, "Not enough webbing: " + v.hits + "/" + NEEDED);
                    int id = Ability.COCOON.ordinal();
                    READY_AT.put(p.getUUID() + ":" + id, (long) p.server.getTickCount() + 200);
                    Network.to(p, new Network.Cooldown(id, 200));
                }
                it.remove();
            }
        }
    }

    private static boolean onTarget(ServerPlayer p, LivingEntity target) {
        Vec3 to = target.getBoundingBox().getCenter().subtract(p.getEyePosition());
        double distance = to.length();
        double allowed = Math.atan(Math.max(target.getBbWidth(), target.getBbHeight()) / 2 / distance) + Math.toRadians(6);
        double off = Math.acos(Math.max(-1, Math.min(1, p.getLookAngle().dot(to.normalize()))));
        return distance < 24 && off <= allowed && p.hasLineOfSight(target);
    }

    static LivingEntity aim(ServerPlayer player, double range) {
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

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        ServerLevel level = player.serverLevel();
        level.playSound(null, player.blockPosition(), sound, SoundSource.PLAYERS, 1f, pitch);
    }
}
