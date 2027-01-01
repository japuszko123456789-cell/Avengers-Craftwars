package com.avengers.craftwars;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

public final class Network {
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(CraftwarsMod.ID, "main"), () -> "14", "14"::equals, "14"::equals);

    // server to client
    public record State(UUID player, int flags) {}
    public record Swing(UUID player, boolean on, Vec3 anchor) {}
    public record Anim(int entity, int type, int ticks) {}
    public record Shot(int shooter, Vec3 to, boolean rightHand) {}
    public record Webbed(int entity, int ticks, boolean cocoon) {}
    public record Barriers(List<Barrier> list, int own) {}
    public record Cooldown(int ability, int ticks) {}
    public record Dodge(Vec3 push) {}
    public record Tether(UUID player, boolean on, Vec3 point) {}
    public record Wrap(int entity, int hits) {}
    public record Blast(int shooter, int bolt, Vec3 to, boolean rightHand, boolean stop) {}
    public record PortalGame(String keys) {}
    public record Anger(int value) {}
    public record Vine(int caster, int kind, net.minecraft.world.phys.Vec3 at, int ticks, float size) {}
    public record PortalShape(UUID owner, Vec3 at, int facing, int stage, int ticks) {}
    public record PortalScene(UUID owner, int[] where, int[] states) {}
    public record Frozen(int caster, Vec3 at, int[] entities, int ticks) {}
    public record Bands(int caster, int target, int ticks) {}
    // client to server
    public record PortalResult(boolean won) {}
    public record PortalProgress(int hits) {}
    public record Use(int ability) {}
    public record SwingInput(boolean on, Vec3 anchor) {}
    public record Toggle(int flag) {}
    public record Roll() {}
    public record Punch(int barrier) {}
    public record Leash(int entity) {}
    public record Leashed(int entity, UUID holder, boolean on) {}
    public record BarrierHit(int barrier, int hits) {}

    private static int next;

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
                ServerPlayer player = ctx.get().getSender();
                if (player != null) handle.accept(player, msg);
            });
            ctx.get().setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    private static void vec(FriendlyByteBuf buf, Vec3 v) {
        buf.writeDouble(v.x);
        buf.writeDouble(v.y);
        buf.writeDouble(v.z);
    }

    private static Vec3 vec(FriendlyByteBuf buf) {
        return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void register() {
        toClient(State.class, (m, b) -> { b.writeUUID(m.player()); b.writeVarInt(m.flags()); },
                b -> new State(b.readUUID(), b.readVarInt()), m -> ClientData.state(m));
        toClient(Swing.class, (m, b) -> { b.writeUUID(m.player()); b.writeBoolean(m.on()); vec(b, m.anchor()); },
                b -> new Swing(b.readUUID(), b.readBoolean(), vec(b)), m -> ClientData.swing(m));
        toClient(Anim.class, (m, b) -> { b.writeVarInt(m.entity()); b.writeVarInt(m.type()); b.writeVarInt(m.ticks()); },
                b -> new Anim(b.readVarInt(), b.readVarInt(), b.readVarInt()), m -> ClientData.anim(m));
        toClient(Shot.class, (m, b) -> { b.writeVarInt(m.shooter()); vec(b, m.to()); b.writeBoolean(m.rightHand()); },
                b -> new Shot(b.readVarInt(), vec(b), b.readBoolean()), m -> ClientData.shot(m));
        toClient(Webbed.class, (m, b) -> { b.writeVarInt(m.entity()); b.writeVarInt(m.ticks()); b.writeBoolean(m.cocoon()); },
                b -> new Webbed(b.readVarInt(), b.readVarInt(), b.readBoolean()), m -> ClientData.webbed(m));
        toClient(Barriers.class, (m, b) -> {
                    b.writeVarInt(m.own());
                    b.writeVarInt(m.list().size());
                    for (Barrier w : m.list()) { b.writeVarInt(w.id()); vec(b, w.a()); vec(b, w.b()); vec(b, w.side()); }
                },
                b -> {
                    int own = b.readVarInt();
                    int n = b.readVarInt();
                    List<Barrier> list = new ArrayList<>();
                    for (int i = 0; i < n; i++) list.add(new Barrier(b.readVarInt(), vec(b), vec(b), vec(b)));
                    return new Barriers(list, own);
                }, m -> ClientData.barriers(m));
        toClient(Cooldown.class, (m, b) -> { b.writeVarInt(m.ability()); b.writeVarInt(m.ticks()); },
                b -> new Cooldown(b.readVarInt(), b.readVarInt()), m -> ClientData.cooldown(m));
        toClient(Dodge.class, (m, b) -> vec(b, m.push()), b -> new Dodge(vec(b)), m -> ClientData.dodge(m));

        toClient(Tether.class, (m, b) -> { b.writeUUID(m.player()); b.writeBoolean(m.on()); vec(b, m.point()); },
                b -> new Tether(b.readUUID(), b.readBoolean(), vec(b)), m -> ClientData.tether(m));

        toClient(Wrap.class, (m, b) -> { b.writeVarInt(m.entity()); b.writeVarInt(m.hits()); },
                b -> new Wrap(b.readVarInt(), b.readVarInt()), m -> ClientData.wrap(m));
        toClient(BarrierHit.class, (m, b) -> { b.writeVarInt(m.barrier()); b.writeVarInt(m.hits()); },
                b -> new BarrierHit(b.readVarInt(), b.readVarInt()), m -> ClientData.barrierHit(m));
        toServer(Punch.class, (m, b) -> b.writeVarInt(m.barrier()), b -> new Punch(b.readVarInt()),
                (p, m) -> Webs.punch(p, m.barrier()));

        toClient(Leashed.class, (m, b) -> { b.writeVarInt(m.entity()); b.writeUUID(m.holder()); b.writeBoolean(m.on()); },
                b -> new Leashed(b.readVarInt(), b.readUUID(), b.readBoolean()), m -> ClientData.leashed(m));
        toServer(Leash.class, (m, b) -> b.writeVarInt(m.entity()), b -> new Leash(b.readVarInt()), (p, m) -> {
            if (m.entity() < 0) Webs.releaseAll(p);
            else if (p.level().getEntity(m.entity()) instanceof net.minecraft.world.entity.Mob mob) Webs.toggleLead(p, mob);
        });

        toClient(Blast.class, (m, b) -> {
                    b.writeVarInt(m.shooter()); b.writeVarInt(m.bolt()); vec(b, m.to());
                    b.writeBoolean(m.rightHand()); b.writeBoolean(m.stop());
                },
                b -> new Blast(b.readVarInt(), b.readVarInt(), vec(b), b.readBoolean(), b.readBoolean()),
                m -> ClientData.blast(m));
        toClient(PortalGame.class, (m, b) -> b.writeUtf(m.keys()), b -> new PortalGame(b.readUtf()),
                m -> PortalScreen.open(m));
        toClient(Anger.class, (m, b) -> b.writeVarInt(m.value()), b -> new Anger(b.readVarInt()),
                m -> ClientData.anger = m.value());
        toClient(Vine.class, (m, b) -> { b.writeVarInt(m.caster()); b.writeVarInt(m.kind()); vec(b, m.at());
                    b.writeVarInt(m.ticks()); b.writeFloat(m.size()); },
                b -> new Vine(b.readVarInt(), b.readVarInt(), vec(b), b.readVarInt(), b.readFloat()),
                m -> GrootFx.add(m));
        toClient(PortalShape.class, (m, b) -> {
                    b.writeUUID(m.owner()); vec(b, m.at()); b.writeVarInt(m.facing()); b.writeVarInt(m.stage());
                    b.writeVarInt(m.ticks());
                },
                b -> new PortalShape(b.readUUID(), vec(b), b.readVarInt(), b.readVarInt(), b.readVarInt()),
                m -> Magic.portal(m));
        toClient(PortalScene.class, (m, b) -> { b.writeUUID(m.owner()); b.writeVarIntArray(m.where()); b.writeVarIntArray(m.states()); },
                b -> new PortalScene(b.readUUID(), b.readVarIntArray(), b.readVarIntArray()), m -> Magic.scene(m));
        toClient(Frozen.class, (m, b) -> {
                    b.writeVarInt(m.caster()); vec(b, m.at()); b.writeVarIntArray(m.entities()); b.writeVarInt(m.ticks());
                },
                b -> new Frozen(b.readVarInt(), vec(b), b.readVarIntArray(), b.readVarInt()), m -> Magic.frozen(m));
        toClient(Bands.class, (m, b) -> { b.writeVarInt(m.caster()); b.writeVarInt(m.target()); b.writeVarInt(m.ticks()); },
                b -> new Bands(b.readVarInt(), b.readVarInt(), b.readVarInt()), m -> Magic.bands(m));
        toServer(PortalProgress.class, (m, b) -> b.writeVarInt(m.hits()), b -> new PortalProgress(b.readVarInt()),
                (p, m) -> Strange.progress(p, m.hits()));
        toServer(PortalResult.class, (m, b) -> b.writeBoolean(m.won()), b -> new PortalResult(b.readBoolean()),
                (p, m) -> Strange.result(p, m.won()));
        toServer(Use.class, (m, b) -> b.writeVarInt(m.ability()), b -> new Use(b.readVarInt()),
                (p, m) -> Abilities.use(p, m.ability()));
        toServer(SwingInput.class, (m, b) -> { b.writeBoolean(m.on()); vec(b, m.anchor()); },
                b -> new SwingInput(b.readBoolean(), vec(b)),
                (p, m) -> {
                    if (!Power.isSpider(p)) return;
                    around(p, new Swing(p.getUUID(), m.on(), m.anchor()));
                    ServerEvents.swinging(p, m.on());
                    // the swinger hears their own sound instantly, this is for everyone else
                    p.level().playSound(p, p.blockPosition(), m.on() ? Sounds.THWIP.get() : Sounds.RELEASE.get(),
                            SoundSource.PLAYERS, 0.8f, 0.9f + p.getRandom().nextFloat() * 0.3f);
                });
        toServer(Roll.class, (m, b) -> {}, b -> new Roll(), (p, m) -> {
            if (Power.isIron(p) && Power.suited(p)) { // superhero landing
                IronMan.landed(p);
                return;
            }
            if (!Power.isSpider(p)) return;
            around(p, new Anim(p.getId(), Abilities.ANIM_ROLL, 12));
            p.level().playSound(p, p.blockPosition(), Sounds.ROLL.get(), SoundSource.PLAYERS, 1f, 1f);
        });
        toServer(Toggle.class, (m, b) -> b.writeVarInt(m.flag()), b -> new Toggle(b.readVarInt()), (p, m) -> {
            if (Power.isIron(p) && m.flag() == Power.SUIT_OFF) {
                IronMan.toggleSuit(p);
                return;
            }
            if (Power.isGroot(p) && m.flag() == Power.SUIT_OFF) {
                Groot.toggle(p);
                return;
            }
            if ((Power.isSpider(p) || Power.isIron(p) && Power.suited(p))
                    && (m.flag() == Power.MASK_OFF || m.flag() == Power.SUIT_OFF)
                    || Power.isStrange(p) && m.flag() == Power.SUIT_OFF) { // no mask to take off
                Power.setFlags(p, Power.flags(p) ^ m.flag());
                sync(p);
                boolean on = (Power.flags(p) & m.flag()) == 0;
                var sound = m.flag() == Power.SUIT_OFF ? (on ? Sounds.SUIT_ON : Sounds.SUIT_OFF)
                        : (on ? Sounds.MASK_ON : Sounds.MASK_OFF);
                p.level().playSound(null, p.blockPosition(), sound.get(), SoundSource.PLAYERS, 1f,
                        0.95f + p.getRandom().nextFloat() * 0.1f);
            }
        });
    }

    /** To everyone who can see this entity, including itself if it is a player. */
    public static void around(Entity entity, Object message) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), message);
    }

    public static void in(net.minecraft.server.level.ServerLevel level, Object message) {
        CHANNEL.send(PacketDistributor.DIMENSION.with(level::dimension), message);
    }

    public static void to(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sync(ServerPlayer player) {
        around(player, new State(player.getUUID(), Power.flags(player)));
    }

    public static void send(Object message) {
        CHANNEL.sendToServer(message);
    }
}
