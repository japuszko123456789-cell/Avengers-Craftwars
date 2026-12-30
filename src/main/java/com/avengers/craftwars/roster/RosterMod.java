package com.avengers.craftwars.roster;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.*;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Everything that plugs the roster into the game. */
public final class RosterMod {
    private static final String ID = com.avengers.craftwars.CraftwarsMod.ID;
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ID);
    public static final RegistryObject<EntityType<RosterEntity>> ENTITY = ENTITIES.register("character",
            () -> EntityType.Builder.<RosterEntity>of(RosterEntity::new, MobCategory.MONSTER)
                    .sized(0.6f, 1.95f).clientTrackingRange(10).build(ID + ":character"));

    public static void init(IEventBus bus) {
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(ENTITY.get(), RosterEntity.attributes().build()));
        RosterNet.register();
        MinecraftForge.EVENT_BUS.register(new RosterMod());
    }

    @SubscribeEvent
    public void reload(AddReloadListenerEvent event) {
        event.addListener(new Roster());
    }

    @SubscribeEvent
    public void sync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) RosterNet.defs(event.getPlayer());
        else event.getPlayerList().getPlayers().forEach(RosterNet::defs);
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Casting.tick();
        event.getServer().getPlayerList().getPlayers().forEach(Playable::tick);
    }

    private static void restore(Player player) {
        if (!(player instanceof ServerPlayer p)) return;
        CharacterDef def = Roster.get(Playable.selected(p));
        Casting.stop(p);
        if (def != null) Playable.apply(p, def);
        RosterNet.selected(p);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent event) { restore(event.getEntity()); }

    @SubscribeEvent
    public void dimension(PlayerEvent.PlayerChangedDimensionEvent event) { restore(event.getEntity()); }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        restore(event.getEntity());
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        CharacterDef def = Roster.get(Playable.selected(p));
        if (def != null) {
            Playable.equip(p, def);
            p.setHealth(p.getMaxHealth());
        }
    }

    /** Character gear is never left on the ground; you get it back when you respawn. */
    @SubscribeEvent
    public void drops(LivingDropsEvent event) {
        event.getDrops().removeIf(item -> Playable.isGear(item.getItem()));
    }

    /** Gear with its own damage number hits for that much. */
    @SubscribeEvent
    public void weapon(LivingHurtEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof Player p)) return;
        var stack = p.getMainHandItem();
        if (stack.hasTag() && stack.getTag().contains("CraftwarsDamage")) event.setAmount(stack.getTag().getFloat("CraftwarsDamage"));
    }

    @SubscribeEvent
    public void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            RosterNet.selectedFor(viewer, target);
        }
    }

    @SubscribeEvent
    public void stopped(ServerStoppedEvent event) {
        Casting.reset();
        Playable.reset();
    }
}
