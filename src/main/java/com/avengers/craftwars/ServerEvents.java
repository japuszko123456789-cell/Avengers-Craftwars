package com.avengers.craftwars;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ServerEvents {
    private record Dodged(Entity threat, long until, long nextAllowed) {}

    private static final java.util.Set<UUID> SWINGING = new java.util.HashSet<>();

    static void swinging(ServerPlayer player, boolean on) {
        if (on) {
            SWINGING.add(player.getUUID());
            player.stopUsingItem();
        } else {
            SWINGING.remove(player.getUUID());
        }
    }

    /** Takes a syringe power away altogether, before the player becomes a roster character. */
    public static void removePowers(ServerPlayer player) {
        if (!Power.has(player)) return;
        powerless(player);
        Power.setFlags(player, 0);
        Network.sync(player);
    }

    /** Stops everything the current power is doing, before it is swapped or removed. */
    static void powerless(ServerPlayer player) {
        if (SWINGING.remove(player.getUUID())) {
            Network.around(player, new Network.Swing(player.getUUID(), false, Vec3.ZERO));
        }
        Webs.releaseAll(player);
        IronMan.stop(player);
        Strange.stop(player);
        Hulk.stop(player);
        Groot.stop(player);
    }

    /** Your hands are on the web: no items while swinging (either side of the game). */
    private static boolean busy(Player player) {
        return player.level().isClientSide() ? ClientData.SWINGS.containsKey(player.getUUID())
                : SWINGING.contains(player.getUUID());
    }

    @SubscribeEvent
    public void onTouch(net.minecraftforge.event.entity.player.PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof Mob mob) || !Power.isSpider(event.getEntity())) return;
        boolean client = event.getLevel().isClientSide();
        if (client ? !ClientData.cocooned(mob) : !Webs.cocooned(mob)) return;
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        event.setCanceled(true); // no trading with a cocoon
    }

    @SubscribeEvent
    public void onUseItem(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickItem event) {
        if (busy(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onUseBlock(net.minecraftforge.event.entity.player.PlayerInteractEvent.RightClickBlock event) {
        if (busy(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onSwingAttack(net.minecraftforge.event.entity.player.AttackEntityEvent event) {
        if (busy(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SWINGING.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer p) {
            Strange.stop(p);
            Hulk.stop(p);
            Groot.stop(p);
        }
    }

    private final Map<UUID, Dodged> dodges = new HashMap<>();

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Abilities.tick();
        IronMan.tick(event.getServer());
        Webs.tick(event.getServer());
        Strange.tick(event.getServer());
        Hulk.tick(event.getServer());
        Groot.tick(event.getServer());
        for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) sense(p);
    }

    /** Spidey sense: notice incoming projectiles and attacking mobs, and dodge. */
    private void sense(ServerPlayer player) {
        if (!Power.isSpider(player) || !player.isAlive() || player.isSpectator()
                || Webs.cocooned(player)) return;
        long now = player.level().getGameTime();
        Dodged last = dodges.get(player.getUUID());
        if (last != null && now < last.nextAllowed() && last.nextAllowed() - now <= 60) return;

        Entity threat = null;
        Vec3 middle = player.getBoundingBox().getCenter();
        for (Projectile p : player.level().getEntitiesOfClass(Projectile.class, player.getBoundingBox().inflate(7))) {
            Vec3 v = p.getDeltaMovement();
            if (p.getOwner() != player && v.length() > 0.3
                    && v.normalize().dot(middle.subtract(p.position()).normalize()) > 0.93) {
                threat = p;
                break;
            }
        }
        if (threat == null) {
            for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(2.5))) {
                if (mob.getTarget() == player && !Webs.cocooned(mob)) {
                    threat = mob;
                    break;
                }
            }
        }
        if (threat == null) return;

        dodges.put(player.getUUID(), new Dodged(threat, now + 16, now + 50));
        Vec3 from = threat.position().subtract(player.position()).multiply(1, 0, 1).normalize();
        Vec3 sideways = new Vec3(-from.z, 0, from.x);
        if (player.getRandom().nextBoolean()) sideways = sideways.scale(-1);
        if (!player.level().noCollision(player, player.getBoundingBox().move(sideways.scale(1.5)).deflate(0.05))) {
            sideways = sideways.scale(-1);
        }
        Network.to(player, new Network.Dodge(sideways.scale(0.75).add(0, 0.3, 0)));
        Network.around(player, new Network.Anim(player.getId(), Abilities.ANIM_DODGE, 12));
    }

    /** Stopped time: the creature does not tick at all, though it can still be hurt and die. */
    @SubscribeEvent
    public void stopped(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        LivingEntity e = event.getEntity();
        if (!e.level().isClientSide && Strange.frozen(e) && !e.isDeadOrDying()) event.setCanceled(true);
    }

    /** Whatever he types, this is what comes out. */
    @SubscribeEvent
    public void onChat(net.minecraftforge.event.ServerChatEvent event) {
        if (Groot.big(event.getPlayer())) event.setMessage(Component.literal("I am Groot."));
    }

    @SubscribeEvent
    public void onAttack(LivingAttackEvent event) {
        // Cocooned creatures cannot hurt anyone
        if (event.getSource().getDirectEntity() instanceof LivingEntity attacker && Webs.cocooned(attacker)) {
            event.setCanceled(true);
            return;
        }
        // nor can anything his magic is holding
        if (event.getSource().getDirectEntity() instanceof LivingEntity attacker && (Strange.helpless(attacker) || Hulk.holding(attacker) || Groot.rooted(attacker))) {
            event.setCanceled(true);
            return;
        }
        // inside his ball of branches, nothing from outside gets through
        if (!event.getEntity().level().isClientSide
                && Groot.shields(event.getEntity(), event.getSource().getSourcePosition())) {
            event.setCanceled(true);
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player
                && Strange.blocks(player, event.getSource().getDirectEntity(), event.getSource().getSourcePosition())) {
            var direct = event.getSource().getDirectEntity();
            if (direct instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow) {
                IronMan.reflect(player, arrow, player.getLookAngle().scale(1.8)); // straight back at them
            } else if (direct instanceof Projectile shot) shot.discard();
            event.setCanceled(true);
            return;
        }
        // Arrows glance off the Iron Man suit (refusing the damage makes the game bounce them)
        if (event.getEntity() instanceof ServerPlayer player && (Power.isIron(player) && Power.suited(player) || Hulk.big(player))
                && event.getSource().getDirectEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow arrow) {
            event.setCanceled(true);
            IronMan.ricochet(player, arrow);
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            Dodged d = dodges.get(player.getUUID());
            if (d != null && player.level().getGameTime() <= d.until()
                    && (event.getSource().getDirectEntity() == d.threat() || event.getSource().getEntity() == d.threat())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onLiving(LivingEvent.LivingTickEvent event) {
        if (!event.getEntity().level().isClientSide()) Webs.tickCreature(event.getEntity());
    }

    @SubscribeEvent
    public void onStopped(ServerStoppedEvent event) {
        Abilities.reset();
        IronMan.reset();
        Webs.reset();
        Strange.reset();
        Hulk.reset();
        Groot.reset();
        dodges.clear();
        SWINGING.clear();
    }

    private static void refresh(Player entity) {
        if (entity instanceof ServerPlayer player) {
            Network.sync(player);
            Webs.sendTo(player);
        }
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            IronMan.stop(p);
            Strange.stop(p);
            Hulk.stop(p);
            Groot.stop(p);
        }
        refresh(event.getEntity());
    }

    @SubscribeEvent
    public void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        SWINGING.remove(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer p) {
            IronMan.stop(p);
            Strange.stop(p);
            Hulk.stop(p);
            Groot.stop(p);
        }
        refresh(event.getEntity());
    }

    @SubscribeEvent
    public void onDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        SWINGING.remove(event.getEntity().getUUID());
        refresh(event.getEntity());
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer viewer)) return;
        if (event.getTarget() instanceof ServerPlayer target) {
            Network.to(viewer, new Network.State(target.getUUID(), Power.flags(target)));
        }
        if (event.getTarget() instanceof LivingEntity living && Webs.cocooned(living)) {
            Network.to(viewer, new Network.Webbed(living.getId(), Webs.cocoonTicks(living), true));
            Webs.sendLead(viewer, living);
        }
    }

    @SubscribeEvent
    public void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof Player player && (Power.isSpider(player)
                || Power.isIron(player) && Power.suited(player) || Hulk.big(player))) event.setCanceled(true);
    }

    /** Getting hurt makes him angry; so does fighting, once he is big. */
    @SubscribeEvent
    public void onHurt(net.minecraftforge.event.entity.living.LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && Power.isHulk(p)) {
            boolean fromMob = event.getSource().getEntity() instanceof LivingEntity other && other != p;
            Hulk.anger(p, Math.min(60, event.getAmount() * 5) + (fromMob ? 6 : 0));
        }
        if (event.getSource().getEntity() instanceof ServerPlayer p && event.getEntity() != p && Hulk.big(p)) {
            Hulk.anger(p, 1.5f);
        }
    }

    @SubscribeEvent
    public void onEffect(net.minecraftforge.event.entity.living.MobEffectEvent.Added event) {
        if (event.getEntity() instanceof ServerPlayer p && event.getOldEffectInstance() == null
                && event.getEffectInstance().getEffect().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL) {
            Hulk.anger(p, 12);
        }
    }

    @SubscribeEvent
    public void onSize(net.minecraftforge.event.entity.EntityEvent.Size event) {
        if (event.getEntity() instanceof Player p && Groot.big(p)) {
            event.setNewSize(event.getNewSize().scale(Groot.WIDE, Groot.TALL));
            event.setNewEyeHeight(event.getNewEyeHeight() * Groot.TALL);
        }
        if (event.getEntity() instanceof Player p && Hulk.big(p)) {
            event.setNewSize(event.getNewSize().scale(1.42f, 1.42f));
            event.setNewEyeHeight(event.getNewEyeHeight() * 1.36f);
        }
    }
}
