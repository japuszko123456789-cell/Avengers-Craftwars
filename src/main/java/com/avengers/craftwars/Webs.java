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

    private static final Map<Integer, Integer> PUNCHED = new HashMap<>();

    public static void punch(ServerPlayer player, int id) {
        Placed hit = BARRIERS.stream().filter(p -> p.web().id() == id && p.level() == player.serverLevel())
                .findFirst().orElse(null);
        if (hit == null || player.isSpectator() || !player.isAlive()
                || hit.web().hit(player.getEyePosition(), player.getLookAngle(), 6) < 0) return;
        int hits = PUNCHED.merge(id, 1, Integer::sum);
        var at = player.getEyePosition().add(player.getLookAngle().scale(2));
        boolean broken = hits >= Barrier.PUNCHES;
        player.serverLevel().playSound(null, at.x, at.y, at.z, broken ? Sounds.TEAR.get() : Sounds.PUNCH.get(),
                net.minecraft.sounds.SoundSource.PLAYERS, 1f, 0.85f + hits * 0.07f);
        Network.BarrierHit message = new Network.BarrierHit(id, hits);
        for (ServerPlayer p : hit.level().players()) Network.to(p, message);
        if (broken) {
            BARRIERS.remove(hit);
            PUNCHED.remove(id);
            send(hit.level());
        }
    }

    private static final String CARRIED = "cw_carried";
    private static final double LEAD = 3.0, SNAP = 24;

    private static final class Lead {
        final ServerPlayer player;
        final Mob mob;
        Vec3 velocity = Vec3.ZERO;

        Lead(ServerPlayer player, Mob mob) {
            this.player = player;
            this.mob = mob;
        }
    }

    private static final Map<UUID, Lead> LEADS = new HashMap<>();

    private static final java.util.Map<java.util.UUID, Long> LAST_TOGGLE = new java.util.HashMap<>();

    /** Puts a web lead on a cocooned creature, or lets it go. */
    public static void toggleLead(ServerPlayer player, Mob mob) {
        if (!Power.isSpider(player) || player.isSpectator() || !player.isAlive() || !cocooned(mob)
                || mob.level() != player.level() || player.distanceTo(mob) > 14 || !player.hasLineOfSight(mob)) return;
        // a held button repeats the click: one toggle per press
        long now = player.level().getGameTime();
        Long last = LAST_TOGGLE.put(player.getUUID(), now);
        if (last != null && now - last >= 0 && now - last < 8) return;
        Lead old = LEADS.get(mob.getUUID());
        if (old != null) {
            letGo(old);
            LEADS.remove(mob.getUUID());
            if (old.player == player) return; // otherwise someone takes it over
        }
        mob.getPersistentData().putBoolean(CARRIED, true);
        mob.setNoAi(true); // we move it ourselves
        LEADS.put(mob.getUUID(), new Lead(player, mob));
        Network.around(mob, new Network.Leashed(mob.getId(), player.getUUID(), true));
        mob.level().playSound(null, mob.blockPosition(), Sounds.BOING.get(), net.minecraft.sounds.SoundSource.PLAYERS, 1f, 1f);
    }

    private static void letGo(Lead lead) {
        if (!lead.mob.isRemoved()) {
            lead.mob.setNoAi(false); // fall; it freezes again once it lands
            lead.mob.setDeltaMovement(lead.velocity);
            Network.around(lead.mob, new Network.Leashed(lead.mob.getId(), lead.player.getUUID(), false));
        }
    }

    private static void tickLeads() {
        LEADS.values().removeIf(lead -> {
            ServerPlayer p = lead.player;
            Mob mob = lead.mob;
            if (p.hasDisconnected() || !p.isAlive() || !Power.isSpider(p) || mob.isRemoved() || !mob.isAlive()
                    || !cocooned(mob) || mob.level() != p.level() || mob.distanceTo(p) > SNAP) {
                letGo(lead);
                return true;
            }
            Vec3 to = p.position().add(0, 0.6, 0).subtract(mob.position().add(0, mob.getBbHeight() * 0.5, 0));
            double distance = to.length();
            Vec3 v = lead.velocity.scale(mob.onGround() ? 0.6 : 0.95).add(0, -0.08, 0);
            if (distance > LEAD) {
                Vec3 pull = to.normalize();
                double away = v.dot(pull);
                if (away < 0) v = v.subtract(pull.scale(away));       // the web stops it
                v = v.add(pull.scale(Math.min((distance - LEAD) * 0.12, 0.5)));
                if (mob.horizontalCollision) v = new Vec3(v.x, Math.max(v.y, 0.3), v.z); // hop up ledges
            }
            if (v.length() > 1.5) v = v.normalize().scale(1.5);
            mob.setNoAi(true);
            mob.move(net.minecraft.world.entity.MoverType.SELF, v);
            mob.fallDistance = 0;
            if (mob.verticalCollision && v.y < 0) v = new Vec3(v.x, 0, v.z);
            lead.velocity = v;
            return false;
        });
    }

    /** For players who come into view later. */
    public static void sendLead(ServerPlayer viewer, LivingEntity e) {
        if (!e.getPersistentData().getBoolean(CARRIED)) return;
        Lead lead = LEADS.get(e.getUUID());
        Network.to(viewer, new Network.Leashed(e.getId(), lead == null ? e.getUUID() : lead.player.getUUID(), lead != null));
    }

    public static void reset() {
        LEADS.clear();
        PUNCHED.clear();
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
        for (ServerPlayer p : level.players()) sendTo(p);
    }

    public static void sendTo(ServerPlayer player) {
        Network.to(player, new Network.Barriers(in(player.serverLevel()), count(player)));
    }

    public static void tick(MinecraftServer server) {
        tickLeads();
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
            data.remove(CARRIED);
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
            data.remove(CARRIED);
            data.remove(NO_AI);
        }
    }
}
