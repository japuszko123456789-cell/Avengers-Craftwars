package com.thormod.deadpool;

import com.thormod.ThorMod;
import com.thormod.combat.AbilityManager;
import com.thormod.config.ThorConfig;
import com.thormod.network.Net;
import net.minecraft.nbt.CompoundTag;
import java.util.Locale;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.util.Mth;
import net.minecraft.sounds.SoundEvents;
import com.thormod.registry.ModRegistry;
import java.util.UUID;
import java.util.Map;
import java.util.HashMap;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Server side of the healing factor. All state lives in the player's saved data, so it survives
 * relogging and server restarts.
 */
@Mod.EventBusSubscriber(modid = ThorMod.ID)
public final class DeadpoolManager {
    private static final String POWERS = "thormod.deadpool";
    private static final String INJURY = "thormod.injury";
    private static final String SCENE_YAW = "thormod.sceneYaw";
    private static final String LEFT = "thormod.injuryLeft";
    private static final String TOTAL = "thormod.injuryTotal";

    private record Actor(UUID mob, Vec3 anchor, float yaw) {
    }

    private static final Map<UUID, Actor> ACTORS = new HashMap<>();

    public static boolean hasPowers(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(POWERS);
    }

    public static Injury injury(ServerPlayer p) {
        return Injury.byOrdinal(p.getPersistentData().getInt(INJURY));
    }

    public static void setPowers(ServerPlayer p, boolean now) {
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean(POWERS, now);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        if (!now) {
            heal(p);
            clearArrow(p);
        }
        sync(p, false, -1, 0);
        p.displayClientMessage(Component.translatable(now
                ? "message.thormod.deadpool.on" : "message.thormod.deadpool.off"), true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !hasPowers(p)) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return; // /kill and the void still work

        event.setCanceled(true);
        p.setHealth(Math.max(2, p.getMaxHealth() * 0.3F));
        p.clearFire();
        p.removeEffect(MobEffects.POISON);
        p.removeEffect(MobEffects.WITHER);

        Injury kind = classify(source);
        clearArrow(p);
        int total = kind.scene + ThorConfig.REGEN_SECONDS.get() * 20;
        CompoundTag data = p.getPersistentData();
        data.putInt(INJURY, kind.ordinal());
        data.putInt(LEFT, total);
        data.putInt(TOTAL, total);
        AbilityManager.interrupt(p);
        p.stopRiding();
        p.stopUsingItem();
        p.setSprinting(false);
        p.setDeltaMovement(0, 0, 0);
        p.hurtMarked = true;

        Entity attacker = source.getEntity();
        float yaw = p.getYRot();
        int attackerId = -1;
        ACTORS.remove(p.getUUID());
        if (attacker instanceof Mob mob && mob.isAlive() && mob.distanceToSqr(p) < 32 * 32) {
            yaw = (float) Math.toDegrees(Math.atan2(-(mob.getX() - p.getX()), mob.getZ() - p.getZ()));
            attackerId = mob.getId();
            Vec3 anchor = null;
            if (kind.reach > 0) {
                Vec3 spot = p.position().add(Vec3.directionFromRotation(0, yaw).scale(kind.reach));
                if (kind == Injury.PHANTOM) spot = spot.add(0, 2.1, 0);
                if (kind == Injury.VEX) spot = spot.add(0, 0.6, 0);
                if (p.level().noCollision(mob, mob.getBoundingBox().move(spot.subtract(mob.position())))) anchor = spot;
                else anchor = mob.position();
            }
            ACTORS.put(p.getUUID(), new Actor(mob.getUUID(), anchor, yaw + 180));
            mob.playAmbientSound();
        }
        data.putFloat(SCENE_YAW, yaw);
        sync(p, true, attackerId, yaw);
        ail(p, ModRegistry.PAIN.get(), kind.scene + 100);
        Injury.Move move = kind.move;
        if (kind.headOnly() || move == Injury.Move.SQUISH || move == Injury.Move.ZAP || move == Injury.Move.DIZZY
                || move == Injury.Move.KNOCK || move == Injury.Move.POP || move == Injury.Move.TOSS) {
            ail(p, ModRegistry.DIZZY.get(), kind.scene + 100);
        }
        if (move == Injury.Move.DROWN || move == Injury.Move.ZAP || move == Injury.Move.DIZZY) {
            ail(p, ModRegistry.BLURRED.get(), kind.scene + 100);
        }
    }

    private static void ail(ServerPlayer p, MobEffect effect, int ticks) {
        p.addEffect(new MobEffectInstance(effect, ticks, 0, false, false, true));
    }

    // ---- headshot ----

    public static final int DAZED_TICKS = 100;
    public static final int ARROW_TICKS = 140;
    private static final String ARROW_AGE = "thormod.arrowAge";
    private static final String ARROW_SIDE = "thormod.arrowSide";

    public static boolean arrowed(ServerPlayer p) {
        return p.getPersistentData().contains(ARROW_AGE);
    }

    private static void clearArrow(ServerPlayer p) {
        if (!arrowed(p)) return;
        p.getPersistentData().remove(ARROW_AGE);
        Net.headArrow(p, -1, 0);
    }

    /** An arrow to the head does not kill: it sticks, dazes, and is pulled out by hand. */
    private static boolean headshot(ServerPlayer p, DamageSource source, float amount) {
        if (!(source.getDirectEntity() instanceof AbstractArrow arrow) || injury(p) != Injury.NONE || arrowed(p)) {
            return false;
        }
        Vec3 motion = arrow.getDeltaMovement();
        // Only the middle of the head counts, so grazes and body hits are ordinary arrows.
        Vec3 centre = new Vec3(p.getX(), p.getEyeY() + 0.02, p.getZ());
        AABB core = new AABB(centre, centre).inflate(0.13);
        Vec3 from = arrow.position().subtract(motion.scale(0.5));
        if (core.clip(from, arrow.position().add(motion.scale(1.5))).isEmpty()) return false;
        Vec3 toward = motion.scale(-1); // where it came from
        double angle = Mth.wrapDegrees(Math.toDegrees(Math.atan2(-toward.x, toward.z)) - p.getYHeadRot());
        // 0 front, 1 back, 2 left, 3 right
        int side = Math.abs(angle) < 50 ? 0 : Math.abs(angle) > 130 ? 1 : angle < 0 ? 2 : 3;
        if (side == 0 && p.isBlocking()) return false;

        arrow.discard();
        p.setHealth(Math.max(2, p.getHealth() - Math.min(amount, 6)));
        p.stopUsingItem();
        p.getPersistentData().putInt(ARROW_AGE, 0);
        p.getPersistentData().putInt(ARROW_SIDE, side);
        AbilityManager.interrupt(p);
        ail(p, ModRegistry.DIZZY.get(), DAZED_TICKS + 30);
        ail(p, ModRegistry.BLURRED.get(), DAZED_TICKS + 20);
        p.playSound(SoundEvents.ARROW_HIT, 1.2F, 0.6F);
        Net.headArrow(p, side, 0);
        return true;
    }

    private static void tickArrow(ServerPlayer p) {
        if (!arrowed(p)) return;
        int age = p.getPersistentData().getInt(ARROW_AGE) + 1;
        if (age >= ARROW_TICKS) p.getPersistentData().remove(ARROW_AGE);
        else p.getPersistentData().putInt(ARROW_AGE, age);
    }

    /** Keeps the attacker planted and facing its victim until the scene is over. */
    private static void holdActor(ServerPlayer p, int age, Injury kind) {
        Actor actor = ACTORS.get(p.getUUID());
        if (actor == null) return;
        if (age >= kind.scene || !(p.serverLevel().getEntity(actor.mob()) instanceof Mob mob) || !mob.isAlive()) {
            ACTORS.remove(p.getUUID());
            return;
        }
        mob.getNavigation().stop();
        Vec3 at = actor.anchor() == null ? mob.position() : actor.anchor();
        mob.moveTo(at.x, at.y, at.z, actor.yaw(), 0);
        mob.setYHeadRot(actor.yaw());
        mob.setYBodyRot(actor.yaw());
        mob.setDeltaMovement(0, 0, 0);
        mob.invulnerableTime = 10;
    }

    private static Injury classify(DamageSource source) {
        if (source.is(DamageTypeTags.IS_FALL) && source.getEntity() == null) return Injury.FALL;
        Entity e = source.getEntity();
        if (e != null) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
            if (id.getNamespace().equals("minecraft")) {
                for (Injury kind : Injury.values()) {
                    if (kind.name().toLowerCase(Locale.ROOT).equals(id.getPath())) return kind;
                }
            }
        }
        if (source.is(DamageTypeTags.IS_EXPLOSION)) return Injury.EXPLOSION;
        if (source.is(DamageTypes.LAVA)) return Injury.LAVA;
        if (source.is(DamageTypeTags.IS_DROWNING)) return Injury.DROWNING;
        if (source.is(DamageTypeTags.IS_FREEZING)) return Injury.FREEZING;
        if (source.is(DamageTypeTags.IS_LIGHTNING)) return Injury.LIGHTNING;
        if (source.is(DamageTypeTags.IS_FIRE)) return Injury.FIRE;
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return Injury.SUFFOCATION;
        if (source.is(DamageTypes.STARVE)) return Injury.STARVING;
        if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH)) return Injury.CACTUS;
        return Injury.OTHER;
    }

    /** A thrown or spat-out head lands a couple of blocks away, so the player goes with it. */
    private static void throwHead(ServerPlayer p) {
        Vec3 away = Vec3.directionFromRotation(0, p.getPersistentData().getFloat(SCENE_YAW));
        Vec3 side = new Vec3(-away.z, 0, away.x);
        for (Vec3 offset : new Vec3[]{away.scale(-2.2), side.scale(2), side.scale(-2)}) {
            if (p.level().noCollision(p, p.getBoundingBox().move(offset))
                    && !p.level().noCollision(p, p.getBoundingBox().move(offset).move(0, -1.2, 0))) {
                p.teleportTo(p.getX() + offset.x, p.getY(), p.getZ() + offset.z);
                return;
            }
        }
    }

    private static void heal(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (injury(p).crawls()) p.setForcedPose(null);
        if (injury(p) != Injury.NONE) {
            p.removeEffect(ModRegistry.PAIN.get());
            p.removeEffect(ModRegistry.DIZZY.get());
            p.removeEffect(ModRegistry.BLURRED.get());
        }
        ACTORS.remove(p.getUUID());
        data.remove(INJURY);
        data.remove(LEFT);
        data.remove(TOTAL);
    }

    private static void sync(ServerPlayer p, boolean fresh, int attackerId, float yaw) {
        CompoundTag data = p.getPersistentData();
        Net.deadpool(p, new Net.Deadpool(p.getId(), hasPowers(p), data.getInt(INJURY),
                data.getInt(LEFT), data.getInt(TOTAL), fresh, attackerId, yaw));
    }

    @SubscribeEvent
    public static void onTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || !p.isAlive() || !hasPowers(p)) return;
        if (p.getHealth() < p.getMaxHealth() && p.tickCount % 15 == 0) p.heal(1);

        // Arrows work their way out one at a time.
        if (p.getArrowCount() > 0 && p.tickCount % 80 == 0) {
            p.setArrowCount(p.getArrowCount() - 1);
            Net.arrowOut(p);
        }

        tickArrow(p);
        Injury kind = injury(p);
        if (kind == Injury.NONE) return;
        int left = p.getPersistentData().getInt(LEFT) - 1;
        if (left <= 0) {
            heal(p);
            sync(p, false, -1, 0);
            p.displayClientMessage(Component.translatable("message.thormod.deadpool.healed"), true);
        } else {
            p.getPersistentData().putInt(LEFT, left);
            int age = p.getPersistentData().getInt(TOTAL) - left;
            holdActor(p, age, kind);
            if (kind.headOnly() && age == kind.pop) throwHead(p);
            // The cause may still be around you, so it cannot build up again.
            p.clearFire();
            p.setAirSupply(p.getMaxAirSupply());
            p.setTicksFrozen(0);
            if (kind.crawls() && age >= kind.scene) {
                p.setForcedPose(Pose.SWIMMING);
                p.setSprinting(false);
            }
        }
    }

    // While regrowing, nothing can finish the job.
    @SubscribeEvent
    public static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && hasPowers(p) && !p.isCreative() && !p.isSpectator()
                && headshot(p, event.getSource(), event.getAmount())) {
            event.setCanceled(true);
            return;
        }
        if (event.getEntity() instanceof ServerPlayer p && injury(p) != Injury.NONE
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // Mobs keep their target and keep swinging; the hits just cannot finish you.

    /** Nothing can be held or used with a hand that has not grown back. */
    private static boolean handBusy(ServerPlayer p, InteractionHand hand) {
        if (arrowed(p)) return true;
        Injury kind = injury(p);
        if (kind == Injury.NONE) return false;
        CompoundTag data = p.getPersistentData();
        if (data.getInt(TOTAL) - data.getInt(LEFT) < kind.scene || kind.move == Injury.Move.SQUISH) return true;
        boolean right = (hand == InteractionHand.MAIN_HAND) == (p.getMainArm() == HumanoidArm.RIGHT);
        return kind.lost(right ? Injury.Parts.RIGHT_ARM : Injury.Parts.LEFT_ARM);
    }

    @SubscribeEvent
    public static void onPlayerAttack(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && handBusy(p, InteractionHand.MAIN_HAND)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() instanceof ServerPlayer p && handBusy(p, event.getHand())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer p && handBusy(p, event.getHand())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onUseEntity(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer p && handBusy(p, event.getHand())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onBreakBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getEntity() instanceof ServerPlayer p && handBusy(p, InteractionHand.MAIN_HAND)) {
            event.setCanceled(true);
        }
    }

    // ---- keeping clients up to date ----

    @SubscribeEvent
    public static void onRealDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && injury(p) != Injury.NONE && !event.isCanceled()) {
            heal(p);
            sync(p, false, -1, 0);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            sync(p, false, -1, 0);
            if (arrowed(p)) {
                Net.headArrow(p, p.getPersistentData().getInt(ARROW_SIDE), p.getPersistentData().getInt(ARROW_AGE));
            }
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p, false, -1, 0);
    }

    @SubscribeEvent
    public static void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) sync(p, false, -1, 0);
    }

    @SubscribeEvent
    public static void onTracking(PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof ServerPlayer target && event.getEntity() instanceof ServerPlayer viewer) {
            CompoundTag data = target.getPersistentData();
            Net.deadpoolTo(viewer, new Net.Deadpool(target.getId(), hasPowers(target), data.getInt(INJURY),
                    data.getInt(LEFT), data.getInt(TOTAL), false, -1, 0));
        }
    }
}
