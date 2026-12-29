package com.avengers.craftwars.roster;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/** The roster's own messages. */
public final class RosterNet {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(com.avengers.craftwars.CraftwarsMod.ID, "roster"), () -> "1", "1"::equals, "1"::equals);

    public record Defs(Map<ResourceLocation, String> defs) {}
    public record Selected(UUID player, String character) {}
    public record Anim(int entity, String anim) {}
    public record Cooldown(int slot, int ticks) {}
    public record Bar(UUID bar, int phase, int phases, String difficulty, String casting) {}
    public record Select(String character) {}
    public record Use(int slot) {}

    private static int next;

    static void register() {
        toClient(Defs.class, (m, b) -> b.writeMap(m.defs(), FriendlyByteBuf::writeResourceLocation,
                        (buf, s) -> buf.writeUtf(s, 262144)),
                b -> new Defs(b.readMap(FriendlyByteBuf::readResourceLocation, buf -> buf.readUtf(262144))),
                m -> Roster.receive(m.defs()));
        toClient(Selected.class, (m, b) -> { b.writeUUID(m.player()); b.writeUtf(m.character()); },
                b -> new Selected(b.readUUID(), b.readUtf()), m -> com.avengers.craftwars.roster.client.RosterClient.selected(m));
        toClient(Anim.class, (m, b) -> { b.writeVarInt(m.entity()); b.writeUtf(m.anim()); },
                b -> new Anim(b.readVarInt(), b.readUtf()), m -> com.avengers.craftwars.roster.client.RosterClient.anim(m));
        toClient(Cooldown.class, (m, b) -> { b.writeVarInt(m.slot()); b.writeVarInt(m.ticks()); },
                b -> new Cooldown(b.readVarInt(), b.readVarInt()), m -> com.avengers.craftwars.roster.client.RosterClient.cooldown(m));
        toClient(Bar.class, (m, b) -> {
                    b.writeUUID(m.bar()); b.writeVarInt(m.phase()); b.writeVarInt(m.phases());
                    b.writeUtf(m.difficulty()); b.writeUtf(m.casting());
                },
                b -> new Bar(b.readUUID(), b.readVarInt(), b.readVarInt(), b.readUtf(), b.readUtf()),
                m -> com.avengers.craftwars.roster.client.RosterClient.bar(m));
        toServer(Select.class, (m, b) -> b.writeUtf(m.character()), b -> new Select(b.readUtf()),
                (p, m) -> Playable.select(p, m.character().isEmpty() ? null : ResourceLocation.tryParse(m.character())));
        toServer(Use.class, (m, b) -> b.writeVarInt(m.slot()), b -> new Use(b.readVarInt()),
                (p, m) -> Playable.use(p, m.slot()));
    }

    private static <T> void toClient(Class<T> type, BiConsumer<T, FriendlyByteBuf> write,
                                     Function<FriendlyByteBuf, T> read, Consumer<T> handle) {
        CHANNEL.registerMessage(next++, type, write, read, (msg, ctx) -> {
            ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> handle.accept(msg)));
            ctx.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    private static <T> void toServer(Class<T> type, BiConsumer<T, FriendlyByteBuf> write,
                                     Function<FriendlyByteBuf, T> read, BiConsumer<ServerPlayer, T> handle) {
        CHANNEL.registerMessage(next++, type, write, read, (msg, ctx) -> {
            ctx.get().enqueueWork(() -> {
                ServerPlayer sender = ctx.get().getSender();
                if (sender != null) handle.accept(sender, msg);
            });
            ctx.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void send(Object message) { CHANNEL.sendToServer(message); }

    static void to(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    private static void around(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player), message);
    }

    static void defs(ServerPlayer player) {
        Map<ResourceLocation, String> defs = new LinkedHashMap<>();
        for (CharacterDef d : Roster.all()) defs.put(d.id, d.json);
        to(player, new Defs(defs));
    }

    private static Selected of(ServerPlayer player) {
        ResourceLocation id = Playable.selected(player);
        return new Selected(player.getUUID(), id == null ? "" : id.toString());
    }

    static void selected(ServerPlayer player) { around(player, of(player)); }
    static void selectedFor(ServerPlayer viewer, ServerPlayer target) { to(viewer, of(target)); }
    static void anim(ServerPlayer player, String anim) { around(player, new Anim(player.getId(), anim)); }
    static void cooldown(ServerPlayer player, int slot, int ticks) { to(player, new Cooldown(slot, ticks)); }

    private static Bar message(ServerBossEvent bar, RosterEntity boss, int phase, String casting) {
        return new Bar(bar.getId(), phase, boss.difficulty().phases, boss.difficulty().title, casting);
    }

    static void barFor(ServerPlayer player, ServerBossEvent bar, RosterEntity boss, int phase) {
        to(player, message(bar, boss, phase, ""));
    }

    /** Sent only when the phase changes. */
    static void bar(ServerBossEvent bar, RosterEntity boss, int phase) {
        if (boss.tickCount % 20 != 0) return;
        for (ServerPlayer p : bar.getPlayers()) to(p, message(bar, boss, phase, ""));
    }

    static void casting(ServerBossEvent bar, String name) {
        if (bar == null) return;
        for (ServerPlayer p : bar.getPlayers()) to(p, new Bar(bar.getId(), 0, 0, "", name));
    }
}
