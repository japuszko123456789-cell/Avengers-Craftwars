package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Everything the client knows: suit states, swings, animations, webs and cooldowns. */
public final class ClientData {
    public static final Map<UUID, Integer> FLAGS = new HashMap<>();
    public static final Map<UUID, Vec3> SWINGS = new HashMap<>();
    public static final Map<Integer, Act> ANIMS = new HashMap<>();
    public static final Map<Integer, Web> WEBBED = new HashMap<>();
    public static List<Barrier> barriers = new ArrayList<>();
    public static final Map<UUID, Vec3> TETHERS = new HashMap<>();
    private static final Map<Integer, Integer> BORN = new HashMap<>();
    public static final Map<Integer, Wrapping> WRAPPING = new HashMap<>();
    public record Wrapping(int hits, int until) {}
    public static Vec3 preview;
    public static int myBarriers;
    /** cocooned creature id -> who leads it */
    public static final Map<Integer, UUID> LEASHED = new HashMap<>();
    /** creatures that were picked up: no more floor webs */
    public static final java.util.Set<Integer> CARRIED = new java.util.HashSet<>();

    /** A repulsor bolt in flight. It leaves from wherever the palm is when it is first drawn. */
    public static final class Zap {
        final int shooter, id, start;
        final boolean right;
        Vec3 to, from;
        double end = -1; // how far it gets before it hits something

        Zap(Network.Blast m, int start) {
            this.shooter = m.shooter();
            this.id = m.bolt();
            this.right = m.rightHand();
            this.to = m.to();
            this.start = start;
        }
    }

    public static final List<Zap> ZAPS = new ArrayList<>();

    static void blast(Network.Blast m) {
        if (!m.stop()) {
            ZAPS.add(new Zap(m, ticks));
            return;
        }
        for (Zap zap : ZAPS) {
            if (zap.id != m.bolt()) continue;
            if (zap.from == null) zap.to = m.to();
            zap.end = zap.from == null ? -2 : zap.from.distanceTo(m.to()); // -2: hit before it was ever drawn
        }
    }

    public static boolean holdsLead(Player p) {
        return LEASHED.containsValue(p.getUUID());
    }
    /** barrier id -> {times punched, when last punched} */
    public static final Map<Integer, int[]> PUNCHED = new HashMap<>();
    public static int attachedAt;
    public static final int[] COOLDOWN = new int[Ability.values().length];
    public static int ticks, senseTicks, anger; // anger is in tenths of a percent
    public static float angerShown; // what the bar draws, easing towards it
    public static long angerDrawn;

    public record Act(int type, int start, int length) {}
    public record Web(int until, int start, boolean cocoon) {}

    public static void clear() {
        FLAGS.clear();
        TETHERS.clear();
        WRAPPING.clear();
        BORN.clear();
        preview = null;
        Motion.clear();
        SWINGS.clear();
        ANIMS.clear();
        WEBBED.clear();
        barriers = new ArrayList<>();
        myBarriers = 0;
        LEASHED.clear();
        CARRIED.clear();
        ZAPS.clear();
        IronClient.clear();
        PUNCHED.clear();
        Arrays.fill(COOLDOWN, 0);
        senseTicks = 0;
    }

    public static Act act(Entity e) {
        Act a = ANIMS.get(e.getId());
        return a != null && ticks - a.start() < a.length() ? a : null;
    }

    public static Web web(Entity e) {
        Web w = e == null ? null : WEBBED.get(e.getId());
        return w != null && ticks < w.until() ? w : null;
    }

    public static boolean cocooned(Entity e) {
        Web w = web(e);
        return w != null && w.cocoon();
    }

    static void state(Network.State m) {
        FLAGS.put(m.player(), m.flags());
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            Player p = mc.level.getPlayerByUUID(m.player());
            if (p != null) Power.setFlags(p, m.flags());
        }
        var level = Minecraft.getInstance().level;
        if (level != null) { // the Hulk is a bigger shape
            var who = level.getPlayerByUUID(m.player());
            if (who != null) who.refreshDimensions();
        }
    }

    static void swing(Network.Swing m) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && me.getUUID().equals(m.player())) return; // own swing is handled locally
        if (m.on()) SWINGS.put(m.player(), m.anchor()); else SWINGS.remove(m.player());
    }

    static void anim(Network.Anim m) {
        // your own roll already started when you landed
        LocalPlayer me = Minecraft.getInstance().player;
        if ((m.type() == Abilities.ANIM_ROLL || m.type() == Abilities.ANIM_LAND)
                && me != null && me.getId() == m.entity()) return;
        ANIMS.put(m.entity(), new Act(m.type(), ticks, m.ticks()));
    }

    static void shot(Network.Shot m) {
        Ropes.shoot(m.shooter(), m.to(), m.rightHand());
    }

    static void webbed(Network.Webbed m) {
        Web old = WEBBED.get(m.entity());
        if (old != null && old.cocoon() && !m.cocoon() && ticks < old.until()) return;
        if (m.cocoon()) CARRIED.remove(m.entity());
        WEBBED.put(m.entity(), new Web(ticks + m.ticks(), ticks, m.cocoon()));
    }

    static void barriers(Network.Barriers m) {
        // Removed barriers break into falling pieces
        for (Barrier old : barriers) {
            if (m.list().stream().noneMatch(b -> b.id() == old.id())) Ropes.crumble(old);
        }
        barriers = new ArrayList<>(m.list());
        myBarriers = m.own();
        for (Barrier b : barriers) BORN.putIfAbsent(b.id(), ticks);
        BORN.keySet().removeIf(id -> barriers.stream().noneMatch(b -> b.id() == id));
    }

    public static int barrierTicksLeft(int id) {
        return 1200 - (ticks - BORN.getOrDefault(id, ticks));
    }

    static void wrap(Network.Wrap m) {
        WRAPPING.put(m.entity(), new Wrapping(m.hits(), ticks + 40));
    }

    public static Wrapping wrapping(Entity e) {
        Wrapping w = WRAPPING.get(e.getId());
        return w != null && ticks < w.until() ? w : null;
    }

    static void barrierHit(Network.BarrierHit m) {
        PUNCHED.put(m.barrier(), new int[]{m.hits(), ticks});
        for (Barrier b : barriers) { // bits fly off
            if (b.id() != m.barrier()) continue;
            for (int i = 0; i < 6; i++) Ropes.bit(b.a().lerp(b.b(), Math.random()), Vec3.ZERO);
        }
    }

    static void leashed(Network.Leashed m) {
        CARRIED.add(m.entity());
        if (m.on()) LEASHED.put(m.entity(), m.holder()); else LEASHED.remove(m.entity());
    }

    static void tether(Network.Tether m) {
        if (m.on()) TETHERS.put(m.player(), m.point()); else TETHERS.remove(m.player());
    }

    static void cooldown(Network.Cooldown m) {
        if (m.ability() >= 0 && m.ability() < COOLDOWN.length) COOLDOWN[m.ability()] = m.ticks();
    }

    static void dodge(Network.Dodge m) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null) return;
        me.setDeltaMovement(m.push());
        senseTicks = 25;
        me.playSound(Sounds.SENSE.get(), 1f, 1f);
    }
}
