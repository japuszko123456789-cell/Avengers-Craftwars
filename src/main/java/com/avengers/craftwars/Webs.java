package com.avengers.craftwars;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Server side: barriers and webbed or cocooned creatures. */
public final class Webs {
    private static final String UNTIL = "cw_cocoon_until", NO_AI = "cw_had_no_ai";

    private record Placed(Barrier web, ServerLevel level, UUID owner, int dies) {}

    private static final List<Placed> BARRIERS = new ArrayList<>();
    private static int nextId;

    public static void reset() {
        BARRIERS.clear();
    }

    public static int count(ServerPlayer player) {
        return (int) BARRIERS.stream().filter(p -> p.owner().equals(player.getUUID())).count();
    }

    public static void addBarrier(ServerPlayer player, Vec3 a, Vec3 b, Vec3 side) {
        while (count(player) >= 5) { // the oldest one goes first
            Placed oldest = BARRIERS.stream().filter(p -> p.owner().equals(player.getUUID())).findFirst().get();
            BARRIERS.remove(oldest);
            send(oldest.level());
        }
        BARRIERS.add(new Placed(new Barrier(nextId++, a, b, side), player.serverLevel(), player.getUUID(),
                player.server.getTickCount() + 1200));
        send(player.serverLevel());
    }

    private static List<Barrier> in(ServerLevel level) {
        return BARRIERS.stream().filter(p -> p.level() == level).map(Placed::web).toList();
    }

    private static void send(ServerLevel level) {
        Network.Barriers message = new Network.Barriers(in(level));
        for (ServerPlayer p : level.players()) Network.to(p, message);
    }

    public static void sendTo(ServerPlayer player) {
        Network.to(player, new Network.Barriers(in(player.serverLevel())));
    }

    public static void tick(MinecraftServer server) {
        Set<ServerLevel> changed = new HashSet<>();
        BARRIERS.removeIf(p -> {
            boolean old = server.getTickCount() >= p.dies();
            if (old) changed.add(p.level());
            return old;
        });
        changed.forEach(Webs::send);
        for (Placed p : BARRIERS) {
            for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.web().bounds())) {
                if (!(e instanceof Player) && !e.isSpectator()) {
                    var before = e.getDeltaMovement();
                    p.web().push(e);
                    if (!before.equals(e.getDeltaMovement())) e.hurtMarked = true; // only when touching
                }
            }
        }
    }

    public static boolean cocooned(LivingEntity e) {
        return e.getPersistentData().getLong(UNTIL) > e.level().getGameTime();
    }

    public static int cocoonTicks(LivingEntity e) {
        return (int) Math.max(0, e.getPersistentData().getLong(UNTIL) - e.level().getGameTime());
    }

    public static void web(LivingEntity e, int ticks, boolean cocoon) {
        if (cocoon) {
            CompoundTag data = e.getPersistentData();
            if (e instanceof Mob mob && !data.contains(UNTIL)) data.putBoolean(NO_AI, mob.isNoAi());
            data.putLong(UNTIL, e.level().getGameTime() + ticks);
        }
        Network.around(e, new Network.Webbed(e.getId(), ticks, cocoon));
    }

    /** Holds cocooned creatures still and frees them afterwards, even after a world reload. */
    public static void tickCreature(LivingEntity e) {
        CompoundTag data = e.getPersistentData();
        if (!data.contains(UNTIL)) return;
        if (cocooned(e)) {
            e.setDeltaMovement(0, Math.min(0, e.getDeltaMovement().y), 0);
            if (e instanceof Creeper creeper) creeper.setSwellDir(-1);
            if (e instanceof Mob mob) {
                mob.getNavigation().stop();
                mob.setTarget(null);
                mob.setXxa(0);
                mob.setZza(0);
                if (mob.onGround()) mob.setNoAi(true); // wait until it lands, or it would float
            }
        } else {
            if (e instanceof Mob mob) mob.setNoAi(data.getBoolean(NO_AI));
            data.remove(UNTIL);
            data.remove(NO_AI);
        }
    }
}
