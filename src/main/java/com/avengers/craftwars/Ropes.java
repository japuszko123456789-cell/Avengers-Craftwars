package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Web ropes with physics: they sag, fall, land on blocks and break into pieces. */
public final class Ropes {
    private static final Random RANDOM = new Random();

    private static final class Rope {
        final Vec3[] now, old;
        double segment;
        double width = 0.11;
        int age, life = 50;
        Integer holder;          // entity whose hand holds the start
        boolean right = true;
        boolean pinEnd;
        Vec3 end;
        int flight;              // ticks a shot takes to reach its target
        boolean breaks = true;

        Rope(Vec3 a, Vec3 b, int points) {
            now = new Vec3[points];
            old = new Vec3[points];
            for (int i = 0; i < points; i++) now[i] = old[i] = a.lerp(b, i / (double) (points - 1));
            segment = a.distanceTo(b) / (points - 1);
        }
    }

    private static final List<Rope> LOOSE = new ArrayList<>();
    private static final Map<UUID, Rope> SWINGING = new HashMap<>();

    public static void clear() {
        LOOSE.clear();
        SWINGING.clear();
    }

    public static void shoot(int shooter, Vec3 to, boolean right) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Entity e = mc.level.getEntity(shooter);
        if (!(e instanceof Player player)) return;
        Vec3 from = Hands.world(player, right, 1f);
        Rope r = new Rope(from, to, 9);
        r.holder = shooter;
        r.right = right;
        r.end = to;
        r.flight = 3;
        r.width = 0.09;
        r.life = 40;
        LOOSE.add(r);
    }

    public static void bit(Vec3 at, Vec3 velocity) {
        if (LOOSE.size() > 250) return;
        Rope r = new Rope(at, at.add(rand(0.3), rand(0.3), rand(0.3)), 3);
        for (int i = 0; i < r.old.length; i++) {
            r.old[i] = r.now[i].subtract(velocity).add(rand(0.03), rand(0.03), rand(0.03));
        }
        r.width = 0.05 + RANDOM.nextDouble() * 0.05;
        r.life = 25 + RANDOM.nextInt(30);
        r.breaks = false;
        LOOSE.add(r);
    }

    private static double rand(double size) {
        return (RANDOM.nextDouble() - 0.5) * 2 * size;
    }

    public static void crumble(Barrier b) {
        for (int i = 0; i < 30; i++) {
            bit(b.a().lerp(b.b(), RANDOM.nextDouble()).add(b.side().scale(rand(Barrier.HALF))), Vec3.ZERO);
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        if (level == null) return;

        // Ropes of everyone who is swinging right now
        Set<UUID> active = new HashSet<>();
        for (Player p : level.players()) {
            Vec3 anchor = ClientData.SWINGS.get(p.getUUID());
            if (anchor == null) continue;
            active.add(p.getUUID());
            Rope r = SWINGING.computeIfAbsent(p.getUUID(), id -> {
                Rope n = new Rope(Hands.world(p, true, 1f), anchor, 14);
                n.holder = p.getId();
                n.pinEnd = true;
                n.end = anchor;
                return n;
            });
            Vec3 hand = Hands.world(p, true, 1f);
            r.segment = hand.distanceTo(anchor) / (r.now.length - 1) * 1.01;
            r.old[0] = r.now[0];
            r.now[0] = hand;
            simulate(level, r, true, true);
        }
        // Let go: the rope stays stuck to the ceiling, swings, then breaks
        Iterator<Map.Entry<UUID, Rope>> it = SWINGING.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (active.contains(entry.getKey())) continue;
            Rope r = entry.getValue();
            r.holder = null;
            r.age = 0;
            r.life = 30;
            LOOSE.add(r);
            it.remove();
        }

        List<Rope> broken = new ArrayList<>();
        LOOSE.removeIf(r -> {
            r.age++;
            boolean flying = r.holder != null && r.age <= r.flight;
            if (flying) {
                Entity e = level.getEntity(r.holder);
                if (e instanceof Player p) {
                    Vec3 from = Hands.world(p, r.right, 1f);
                    Vec3 tip = from.lerp(r.end, r.age / (double) r.flight);
                    for (int i = 0; i < r.now.length; i++) {
                        r.old[i] = r.now[i];
                        r.now[i] = from.lerp(tip, i / (double) (r.now.length - 1));
                    }
                    r.segment = from.distanceTo(r.end) / (r.now.length - 1);
                }
                return false;
            }
            if (r.holder != null && r.age > r.flight + 4) r.holder = null;
            if (r.holder != null) {
                Entity e = level.getEntity(r.holder);
                if (e instanceof Player p) r.now[0] = Hands.world(p, r.right, 1f);
                r.pinEnd = true;
            } else if (r.flight > 0) {
                r.pinEnd = r.age < 18;
            }
            simulate(level, r, r.holder != null, r.pinEnd);
            if (r.age < r.life) return false;
            if (r.breaks) broken.add(r);
            return true;
        });
        for (Rope r : broken) {
            for (int i = 0; i < r.now.length; i += 2) bit(r.now[i], r.now[i].subtract(r.old[i]));
        }
    }

    private static void simulate(Level level, Rope r, boolean pinStart, boolean pinEnd) {
        int n = r.now.length;
        for (int i = pinStart ? 1 : 0; i < (pinEnd ? n - 1 : n); i++) {
            Vec3 v = r.now[i].subtract(r.old[i]).scale(0.95);
            r.old[i] = r.now[i];
            Vec3 next = r.now[i].add(v).add(0, -0.06, 0);
            BlockPos pos = BlockPos.containing(next);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                next = r.now[i];       // rest on the block
                r.old[i] = next;
            }
            r.now[i] = next;
        }
        if (pinEnd) r.now[n - 1] = r.end;
        for (int pass = 0; pass < 5; pass++) {
            for (int i = 0; i < n - 1; i++) {
                Vec3 d = r.now[i + 1].subtract(r.now[i]);
                double len = d.length();
                if (len < 1.0E-5) continue;
                boolean fixA = pinStart && i == 0, fixB = pinEnd && i == n - 2;
                Vec3 fix = d.scale((len - r.segment) / len);
                if (!fixA) r.now[i] = r.now[i].add(fix.scale(fixB ? 1 : 0.5));
                if (!fixB) r.now[i + 1] = r.now[i + 1].subtract(fix.scale(fixA ? 1 : 0.5));
            }
        }
    }

    public static void render(PoseStack pose, VertexConsumer out, float partial) {
        Minecraft mc = Minecraft.getInstance();
        for (var entry : SWINGING.entrySet()) draw(mc, pose, out, entry.getValue(), partial);
        for (Rope r : LOOSE) draw(mc, pose, out, r, partial);
    }

    private static void draw(Minecraft mc, PoseStack pose, VertexConsumer out, Rope r, float partial) {
        Vec3 previous = r.old[0].lerp(r.now[0], partial);
        // Stick the first point to the hand every frame so it never lags behind
        if (r.holder != null && mc.level.getEntity(r.holder) instanceof Player p) {
            previous = Hands.world(p, r.right, partial);
        }
        double fade = Math.min(1.0, (r.life - r.age) / 10.0 + 0.3);
        for (int i = 1; i < r.now.length; i++) {
            Vec3 next = r.old[i].lerp(r.now[i], partial);
            Quads.strand(pose, out, previous, next, r.width * fade);
            previous = next;
        }
    }
}
