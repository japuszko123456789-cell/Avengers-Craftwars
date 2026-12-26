package com.thormod.deadpool;

import com.thormod.ThorMod;
import com.thormod.combat.AbilityManager;
import com.thormod.config.ThorConfig;
import com.thormod.network.Net;
import net.minecraft.nbt.CompoundTag;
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
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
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

    public static boolean toggle(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        boolean now = !persisted.getBoolean(POWERS);
        persisted.putBoolean(POWERS, now);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        if (!now) heal(p);
        sync(p, false, -1, 0);
        p.displayClientMessage(Component.translatable(now
                ? "message.thormod.deadpool.on" : "message.thormod.deadpool.off"), true);
        return now;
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
                if (p.level().noCollision(mob, mob.getBoundingBox().move(spot.subtract(mob.position())))) anchor = spot;
                else anchor = mob.position();
            }
            ACTORS.put(p.getUUID(), new Actor(mob.getUUID(), anchor, yaw + 180));
        }
        sync(p, true, attackerId, yaw);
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
        if (source.is(DamageTypeTags.IS_FALL)) return Injury.BROKEN_LEGS;
        if (source.is(DamageTypes.LAVA)) return Injury.LAVA;
        if (source.is(DamageTypeTags.IS_DROWNING)) return Injury.DROWNED;
        if (source.is(DamageTypeTags.IS_FREEZING)) return Injury.FROZEN;
        if (source.is(DamageTypeTags.IS_LIGHTNING)) return Injury.SHOCKED;
        if (source.is(DamageTypeTags.IS_FIRE)) return Injury.BURNED;
        if (source.is(DamageTypes.IN_WALL) || source.is(DamageTypes.CRAMMING)) return Injury.SUFFOCATED;
        if (source.is(DamageTypes.STARVE)) return Injury.STARVED;
        if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH)) return Injury.PRICKLED;
        Entity e = source.getEntity();
        if (e instanceof IronGolem) return Injury.HALVED;
        if (e instanceof WitherSkeleton) return Injury.WITHERED_SIDE; // before the generic skeleton
        if (e instanceof AbstractSkeleton) return Injury.SHOT_LEG;
        if (e instanceof Zombie) return Injury.ZOMBIE_BITE;
        if (e instanceof Creeper || source.is(DamageTypeTags.IS_EXPLOSION)) return Injury.BLOWN_APART;
        if (e instanceof Spider) return Injury.VENOM_LEG;
        if (e instanceof EnderMan) return Injury.HEADLESS;
        if (e instanceof Witch) return Injury.MELTED;
        if (e instanceof Vindicator) return Injury.CHOPPED_ARM;
        if (e instanceof PiglinBrute) return Injury.BOTH_ARMS;
        if (e instanceof Ravager) return Injury.FLATTENED;
        return Injury.KNOCKED_OUT;
    }

    private static void heal(ServerPlayer p) {
        CompoundTag data = p.getPersistentData();
        if (injury(p).crawls) p.setForcedPose(null);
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
            // The cause may still be around you, so it cannot build up again.
            p.clearFire();
            p.setAirSupply(p.getMaxAirSupply());
            p.setTicksFrozen(0);
            if (kind.crawls && age >= kind.scene) {
                p.setForcedPose(Pose.SWIMMING);
                p.setSprinting(false);
            }
        }
    }

    // While regrowing, nothing can finish the job.
    @SubscribeEvent
    public static void onAttacked(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && injury(p) != Injury.NONE
                && !event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            event.setCanceled(true);
        }
    }

    // Mobs keep their target and keep swinging; the hits just cannot finish you.

    /** Nothing can be held or used with a hand that has not grown back. */
    private static boolean handBusy(ServerPlayer p, InteractionHand hand) {
        Injury kind = injury(p);
        if (kind == Injury.NONE) return false;
        CompoundTag data = p.getPersistentData();
        if (data.getInt(TOTAL) - data.getInt(LEFT) < kind.scene || kind == Injury.FLATTENED) return true;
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
        if (event.getEntity() instanceof ServerPlayer p) sync(p, false, -1, 0);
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
