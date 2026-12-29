package com.avengers.craftwars.roster;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;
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

    @SubscribeEvent
    public void commands(RegisterCommandsEvent event) {
        var id = Commands.argument("id", ResourceLocationArgument.id()).suggests((c, b) ->
                SharedSuggestionProvider.suggestResource(Roster.all().stream().map(d -> d.id), b));
        var bossId = Commands.argument("id", ResourceLocationArgument.id()).suggests((c, b) ->
                SharedSuggestionProvider.suggestResource(Roster.all().stream().filter(d -> d.boss).map(d -> d.id), b));
        event.getDispatcher().register(Commands.literal("craftwars")
                .then(Commands.literal("list").executes(c -> {
                    Roster.all().forEach(d -> c.getSource().sendSuccess(() -> Component.literal(
                            d.id + " - " + d.name + " (" + d.faction + (d.boss ? ", boss" : "") + ")"), false));
                    return Roster.all().size();
                }))
                .then(Commands.literal("character")
                        .then(Commands.literal("none").executes(c -> choose(c.getSource(), c.getSource().getPlayerOrException(), null)))
                        .then(id.executes(c -> choose(c.getSource(), c.getSource().getPlayerOrException(),
                                        ResourceLocationArgument.getId(c, "id")))
                                .then(Commands.argument("player", EntityArgument.player()).requires(s -> s.hasPermission(2))
                                        .executes(c -> choose(c.getSource(), EntityArgument.getPlayer(c, "player"),
                                                ResourceLocationArgument.getId(c, "id"))))))
                .then(Commands.literal("boss").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("clear").executes(c -> {
                            int n = 0;
                            for (var level : c.getSource().getServer().getAllLevels()) {
                                for (var e : level.getEntities(ENTITY.get(), x -> true)) {
                                    e.discard();
                                    n++;
                                }
                            }
                            int removed = n;
                            c.getSource().sendSuccess(() -> Component.literal("Removed " + removed), true);
                            return n;
                        }))
                        .then(bossId.then(Commands.argument("difficulty", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(new String[]{"duel", "squad", "raid"}, b))
                                .executes(c -> boss(c.getSource(), ResourceLocationArgument.getId(c, "id"),
                                        StringArgumentType.getString(c, "difficulty")))))));
    }

    private static int choose(CommandSourceStack source, ServerPlayer player, net.minecraft.resources.ResourceLocation id) {
        if (Playable.select(player, id)) return 1;
        source.sendFailure(Component.literal("No selectable character called " + id));
        return 0;
    }

    private static int boss(CommandSourceStack source, net.minecraft.resources.ResourceLocation id, String difficulty) {
        CharacterDef def = Roster.get(id);
        Difficulty d = null;
        for (Difficulty x : Difficulty.values()) if (x.name().equalsIgnoreCase(difficulty)) d = x;
        if (def == null || !def.boss || d == null) {
            source.sendFailure(Component.literal("Use: /craftwars boss <boss id> duel|squad|raid"));
            return 0;
        }
        RosterEntity boss = ENTITY.get().create(source.getLevel());
        if (boss == null) return 0;
        Vec3 look = Vec3.directionFromRotation(0, source.getRotation().y);
        Vec3 at = source.getPosition().add(look.scale(6));
        boss.moveTo(at.x, at.y, at.z, source.getRotation().y + 180, 0);
        boss.setupBoss(def, d);
        source.getLevel().addFreshEntity(boss);
        return 1;
    }
}
