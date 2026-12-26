package com.thormod.combat;

import com.thormod.ThorMod;
import com.thormod.entity.ThrownWeaponEntity;
import com.thormod.item.ThorWeaponItem;
import com.thormod.item.WeaponType;
import com.thormod.network.EffectType;
import com.thormod.network.Net;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server-authoritative state machine for all abilities. */
@Mod.EventBusSubscriber(modid = ThorMod.ID)
public final class AbilityManager {
    public enum Action { PRIMARY, THROW, FLIGHT, DIVE }

    private static final String GRACE_KEY = "thormod.grace";
    private static final String FLIGHT_KEY = "thormod.flight";

    private static final class Session {
        Phase phase = Phase.NONE;
        WeaponType weapon = WeaponType.MJOLNIR;
        int age;
        int fallGrace;
        /** A lagging client is still on the ground at first, so landing only counts after take-off. */
        boolean leftGround;
        UUID projectile;
        Vec3 bifrost;
        long projectileDeadline;
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static Session session(ServerPlayer p) {
        return SESSIONS.computeIfAbsent(p.getUUID(), k -> new Session());
    }

    // ---- requests from clients ----

    public static void request(ServerPlayer p, Action action) {
        if (!p.isAlive() || p.isSpectator() || p.isSleeping() || p.isPassenger()) return;
        if (com.thormod.deadpool.DeadpoolManager.injury(p) != com.thormod.deadpool.Injury.NONE
                || com.thormod.deadpool.DeadpoolManager.arrowed(p)) return;
        ItemStack stack = p.getMainHandItem();
        if (!(stack.getItem() instanceof ThorWeaponItem item)) return;
        WeaponType w = item.type();
        Session s = session(p);

        boolean diveRequest = action == Action.DIVE || action == Action.PRIMARY;
        if (diveRequest && (s.phase == Phase.HOVER || (s.phase == Phase.LAUNCH && s.age > 16))) {
            setPhase(p, s, Phase.DIVE);
            Net.effect(p, EffectType.DIVE, w, p.position(), 0);
            return;
        }
        if (s.phase != Phase.NONE || ThorWeaponItem.isThrown(stack) || s.projectile != null) return;

        switch (action) {
            case PRIMARY -> {
                if (p.isFallFlying() || !ready(p, w, "charge")) return;
                startCooldown(p, w, "charge", w.stats().chargeCooldown.get());
                s.weapon = w;
                s.leftGround = false;
                setPhase(p, s, w == WeaponType.MJOLNIR ? Phase.CHARGE : Phase.CAST);
                p.swing(InteractionHand.MAIN_HAND, true);
                Net.effect(p, EffectType.CHARGE_START, w, p.position(), 0);
            }
            case THROW -> {
                if (!ready(p, w, "throw")) return;
                startCooldown(p, w, "throw", w.stats().throwCooldown.get());
                wear(p, stack, 1);
                if (stack.isEmpty()) return;
                ThrownWeaponEntity e = ThrownWeaponEntity.create(p, stack, w);
                if (!p.level().addFreshEntity(e)) return;
                stack.getOrCreateTag().putUUID(ThorWeaponItem.THROWN_TAG, e.getUUID());
                s.projectile = e.getUUID();
                s.projectileDeadline = p.level().getGameTime() + 240;
                p.swing(InteractionHand.MAIN_HAND, true);
                Net.effect(p, EffectType.THROW, w, p.getEyePosition(), 0);
            }
            case FLIGHT -> {
                if (p.isInWater() || p.isInLava() || p.isFallFlying() || !ready(p, w, "flight")) return;
                if (w == WeaponType.GUNGNIR) {
                    openBifrost(p, s);
                    return;
                }
                // Set now as well as at the end, so relogging cannot skip it.
                startCooldown(p, w, "flight", w.stats().flightCooldown.get() + w.stats().flightDuration.get());
                s.weapon = w;
                s.leftGround = false;
                setPhase(p, s, Phase.LAUNCH);
                Net.effect(p, EffectType.LAUNCH, w, p.position(), 3);
            }
            default -> { }
        }
    }

    /** Ends any ability, for example when the player is maimed. */
    public static void interrupt(ServerPlayer p) {
        Session s = SESSIONS.get(p.getUUID());
        if (s != null && s.phase != Phase.NONE) cancel(p, s);
    }

    // ---- ticking ----

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s == null) return;

        if (s.projectile != null) {
            Entity e = p.serverLevel().getEntity(s.projectile);
            if (e == null || e.isRemoved() || p.level().getGameTime() > s.projectileDeadline) {
                if (e != null) e.discard();
                s.projectile = null;
            }
        }
        if (s.fallGrace > 0) {
            p.resetFallDistance();
            s.fallGrace = p.onGround() || p.isInWater() ? 0 : s.fallGrace - 1;
        }
        if (s.phase == Phase.NONE) return;

        s.age++;
        if (s.phase == Phase.CAST || s.phase == Phase.BIFROST) {
            tickCast(p, s);
            return;
        }
        if (s.phase == Phase.LANDING) {
            if (s.age >= Phase.LANDING_TICKS) setPhase(p, s, Phase.NONE);
            return;
        }
        p.resetFallDistance();
        boolean holding = p.getMainHandItem().getItem() instanceof ThorWeaponItem i && i.type() == s.weapon;
        if (!holding || p.isInWater() || p.isInLava() || p.isPassenger() || p.isFallFlying()
                || p.isSpectator() || !p.isAlive()) {
            cancel(p, s);
            return;
        }
        if (!p.onGround()) s.leftGround = true;
        boolean landed = s.leftGround && p.onGround();
        switch (s.phase) {
            case CHARGE -> {
                if (p.onGround() && ((s.leftGround && s.age >= 8) || s.age >= 20)) chargeImpact(p, s);
                else if (s.age > 30) cancel(p, s);
            }
            case LAUNCH -> {
                if (s.age > 6 && landed) godSlam(p, s);
                else if (s.age >= Phase.LAUNCH_TICKS) setPhase(p, s, Phase.HOVER);
            }
            case HOVER -> {
                if (landed) godSlam(p, s);
                else if (!s.leftGround && s.age > 40) cancel(p, s); // never took off
                else if (s.age >= s.weapon.stats().flightDuration.get()) {
                    setPhase(p, s, Phase.DIVE);
                    Net.effect(p, EffectType.DIVE, s.weapon, p.position(), 0);
                }
            }
            case DIVE -> {
                if (landed) godSlam(p, s);
                else if (s.age > 200) cancel(p, s);
            }
            default -> { }
        }
    }

    private static void tickCast(ServerPlayer p, Session s) {
        boolean holding = p.getMainHandItem().getItem() instanceof ThorWeaponItem i && i.type() == s.weapon;
        if (!holding || !p.isAlive() || p.isSpectator() || p.isPassenger()) {
            setPhase(p, s, Phase.NONE);
            return;
        }
        if (s.phase == Phase.CAST) {
            if (s.age == Phase.CAST_HIT) {
                if (s.weapon == WeaponType.GUNGNIR) beam(p, s.weapon);
                else smite(p, s.weapon);
                wear(p, p.getMainHandItem(), 2);
            }
            if (s.age >= Phase.CAST_TICKS) setPhase(p, s, Phase.NONE);
            return;
        }
        if (s.age == Phase.BIFROST_JUMP && s.bifrost != null) {
            p.teleportTo(s.bifrost.x, s.bifrost.y, s.bifrost.z);
            p.resetFallDistance();
            Net.effect(p, EffectType.BIFROST, s.weapon, s.bifrost, 1);
        }
        if (s.age >= Phase.BIFROST_TICKS) setPhase(p, s, Phase.NONE);
    }

    /** Where the look ray ends: on the first block hit, or at full range. */
    private static BlockHitResult aim(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        return p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
    }

    /** Gungnir: a straight beam that goes through everything in its line and bursts at the end. */
    private static void beam(ServerPlayer p, WeaponType w) {
        Vec3 from = p.getEyePosition();
        Vec3 to = aim(p, 24).getLocation();
        for (Entity e : p.level().getEntities(p, new AABB(from, to).inflate(1.0), x -> Impacts.canHit(p, x))) {
            AABB bounds = e.getBoundingBox().inflate(0.4);
            if (bounds.contains(from) || bounds.clip(from, to).isPresent()) {
                Impacts.hit(p, p, (LivingEntity) e, w.stats().chargeDamage.get(), from, w.stats().knockback.get());
            }
        }
        Impacts.area(p, w, to, w.stats().chargeRadius.get(), w.stats().chargeDamage.get() * 0.5,
                w.stats().knockback.get(), EffectType.BEAM);
    }

    /** Thunderbolt: the sky strikes whatever you are looking at. */
    private static void smite(ServerPlayer p, WeaponType w) {
        Vec3 from = p.getEyePosition();
        Vec3 to = aim(p, 32).getLocation();
        Vec3 nearest = to;
        double best = from.distanceToSqr(to);
        for (Entity e : p.level().getEntities(p, new AABB(from, to).inflate(1.0), x -> Impacts.canHit(p, x))) {
            var clip = e.getBoundingBox().inflate(0.3).clip(from, to);
            if (clip.isPresent() && from.distanceToSqr(clip.get()) < best) {
                best = from.distanceToSqr(clip.get());
                nearest = e.position();
            }
        }
        Impacts.area(p, w, nearest, w.stats().chargeRadius.get(), w.stats().chargeDamage.get(),
                w.stats().knockback.get(), EffectType.SMITE);
    }

    private static void openBifrost(ServerPlayer p, Session s) {
        WeaponType w = s.weapon = WeaponType.GUNGNIR;
        Vec3 target = landingSpot(p);
        if (target == null) {
            p.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "message.thormod.bifrost.none"), true);
            return;
        }
        startCooldown(p, w, "flight", w.stats().flightCooldown.get());
        s.bifrost = target;
        setPhase(p, s, Phase.BIFROST);
        Net.effect(p, EffectType.BIFROST, w, p.position(), 0);
    }

    /** A safe place to stand near where the player is looking, up to 48 blocks away. */
    private static Vec3 landingSpot(ServerPlayer p) {
        BlockHitResult hit = aim(p, 48);
        BlockPos start = hit.getType() == HitResult.Type.MISS ? BlockPos.containing(hit.getLocation())
                : hit.getBlockPos().relative(hit.getDirection());
        var level = p.serverLevel();
        for (int dy = 2; dy >= -40; dy--) {
            BlockPos pos = start.offset(0, dy, 0);
            if (level.isOutsideBuildHeight(pos) || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
                continue;
            }
            BlockPos below = pos.below();
            if (level.getBlockState(below).getCollisionShape(level, below).isEmpty()) continue;
            if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(below).isEmpty()) continue;
            Vec3 at = Vec3.atBottomCenterOf(pos);
            if (level.noCollision(p, p.getBoundingBox().move(at.subtract(p.position())))) return at;
        }
        return null;
    }

    private static void chargeImpact(ServerPlayer p, Session s) {
        WeaponType w = s.weapon;
        Vec3 dir = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 at = p.position().add(dir.scale(1.2));
        setPhase(p, s, Phase.LANDING);
        Impacts.area(p, w, at, w.stats().chargeRadius.get(), w.stats().chargeDamage.get(),
                w.stats().knockback.get(), EffectType.CHARGE_IMPACT);
        wear(p, p.getMainHandItem(), 2);
    }

    private static void godSlam(ServerPlayer p, Session s) {
        WeaponType w = s.weapon;
        setPhase(p, s, Phase.LANDING); // leaving the airborne phases makes this fire exactly once
        startCooldown(p, w, "flight", w.stats().flightCooldown.get());
        Impacts.area(p, w, p.position(), w.stats().slamRadius.get(), w.stats().slamDamage.get(),
                w.stats().knockback.get() * 1.5, EffectType.SLAM);
        wear(p, p.getMainHandItem(), 4);
    }

    private static void cancel(ServerPlayer p, Session s) {
        if (s.phase.airborne()) startCooldown(p, s.weapon, "flight", s.weapon.stats().flightCooldown.get());
        s.fallGrace = 400;
        setPhase(p, s, Phase.NONE);
    }

    private static void setPhase(ServerPlayer p, Session s, Phase phase) {
        s.phase = phase;
        s.age = 0;
        if (phase.airborne()) allowFlight(p);
        else revokeFlight(p);
        Net.phase(p, phase, s.weapon);
    }

    /**
     * Server-side permission only, so climbing does not trip the vanilla anti-flying kick.
     * The client is never told, so it gains no creative flight.
     */
    private static void allowFlight(ServerPlayer p) {
        if (!p.getAbilities().mayfly) {
            p.getAbilities().mayfly = true;
            p.getPersistentData().putBoolean(FLIGHT_KEY, true);
        }
    }

    private static void revokeFlight(ServerPlayer p) {
        if (!p.getPersistentData().getBoolean(FLIGHT_KEY)) return;
        p.getPersistentData().remove(FLIGHT_KEY);
        if (!p.isCreative() && !p.isSpectator()) {
            p.getAbilities().mayfly = false;
            p.getAbilities().flying = false;
        }
    }

    private static void wear(ServerPlayer p, ItemStack stack, int amount) {
        if (!p.getAbilities().instabuild && !stack.isEmpty()) {
            stack.hurtAndBreak(amount, p, x -> x.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        }
    }

    // ---- cooldowns (stored on the player so they survive relogging) ----

    private static boolean ready(ServerPlayer p, WeaponType w, String ability) {
        long until = p.getPersistentData().getLong("thormod.cd." + w.id + "." + ability);
        long left = until - p.server.overworld().getGameTime();
        if (left <= 0) return true;
        p.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                "message.thormod.cooldown", (left + 19) / 20), true);
        return false;
    }

    private static void startCooldown(ServerPlayer p, WeaponType w, String ability, int ticks) {
        p.getPersistentData().putLong("thormod.cd." + w.id + "." + ability,
                p.server.overworld().getGameTime() + ticks);
        Net.cooldown(p, w.id + "." + ability, ticks);
    }

    private static void syncCooldowns(ServerPlayer p) {
        for (WeaponType w : WeaponType.values()) {
            for (String ability : new String[]{"charge", "throw", "flight"}) {
                long left = p.getPersistentData().getLong("thormod.cd." + w.id + "." + ability)
                        - p.server.overworld().getGameTime();
                Net.cooldown(p, w.id + "." + ability, (int) Math.max(0, left));
            }
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) syncCooldowns(p);
    }

    // ---- projectile bookkeeping ----

    public static boolean isProjectileLive(ServerPlayer p, UUID id) {
        Session s = SESSIONS.get(p.getUUID());
        return s != null && id.equals(s.projectile);
    }

    public static void projectileDone(ServerPlayer p, UUID id) {
        Session s = SESSIONS.get(p.getUUID());
        if (s != null && id.equals(s.projectile)) s.projectile = null;
    }

    // ---- safety events ----

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            Session s = SESSIONS.get(p.getUUID());
            if (s != null && (s.phase != Phase.NONE && s.phase != Phase.CAST || s.fallGrace > 0)) event.setCanceled(true);
        }
    }

    private static void drop(ServerPlayer p) {
        Session s = SESSIONS.remove(p.getUUID());
        revokeFlight(p);
        if (s == null) return;
        if (s.projectile != null) {
            Entity e = p.serverLevel().getEntity(s.projectile);
            if (e != null) e.discard();
        }
        if (s.phase != Phase.NONE) Net.phase(p, Phase.NONE, s.weapon);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && !event.isCanceled()) drop(p);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        Session s = SESSIONS.get(p.getUUID());
        if (s != null && (s.phase != Phase.NONE || s.fallGrace > 0)) {
            p.getPersistentData().putBoolean(GRACE_KEY, true);
        }
        drop(p);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        revokeFlight(p); // in case the server stopped mid-flight
        syncCooldowns(p);
        CompoundTag data = p.getPersistentData();
        if (data.getBoolean(GRACE_KEY)) {
            session(p).fallGrace = 400;
            data.remove(GRACE_KEY);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) drop(p);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            Session s = SESSIONS.get(target.getUUID());
            if (s != null && s.phase != Phase.NONE) Net.phaseTo(viewer, target, s.phase, s.weapon);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SESSIONS.clear();
    }
}
