package com.avengers.craftwars;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.UUID;

public final class Network {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CraftwarsMod.ID, "main"), () -> "1", "1"::equals, "1"::equals);

    /** Server to client: does this player have the power? */
    public record Sync(UUID player, boolean powered) {}

    /** Client to server: use a fighting ability (or play a mobility sound). */
    public record Use(int ability) {}

    public static void register() {
        CHANNEL.registerMessage(0, Sync.class,
                (msg, buf) -> { buf.writeUUID(msg.player()); buf.writeBoolean(msg.powered()); },
                buf -> new Sync(buf.readUUID(), buf.readBoolean()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                            () -> () -> ClientEvents.receive(msg.player(), msg.powered())));
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, Use.class,
                (msg, buf) -> buf.writeVarInt(msg.ability()),
                buf -> new Use(buf.readVarInt()),
                (msg, ctx) -> {
                    ctx.get().enqueueWork(() -> {
                        ServerPlayer player = ctx.get().getSender();
                        if (player != null) Abilities.use(player, msg.ability());
                    });
                    ctx.get().setPacketHandled(true);
                },
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sync(ServerPlayer player) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new Sync(player.getUUID(), Power.has(player)));
    }

    public static void syncTo(ServerPlayer target, ServerPlayer viewer) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> viewer), new Sync(target.getUUID(), Power.has(target)));
    }

    public static void send(Ability ability) {
        CHANNEL.sendToServer(new Use(ability.ordinal()));
    }
}
