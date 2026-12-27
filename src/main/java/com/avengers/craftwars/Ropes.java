package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Web ropes with physics: they sag, fall, rest on blocks, then dissolve pixel by pixel. */
public final class Ropes {
    private static final Random RANDOM = new Random();
    private static final int DISSOLVE = 55; // last ticks of life

    private static final class Rope {
        final Vec3[] now, old;
        double segment;
        double width = 0.16;
        int age, life = 90;
        Integer holder;          // entity whose hand holds the start
        boolean right = true;
        boolean pinEnd;
        Vec3 end;
        int flight;              // ticks a shot takes to reach its target

        Rope(Vec3 a, Vec3 b, int points) {
            now = new Vec3[points];
            old = new Vec3[points];
            for (int i = 0; i < points; i++) now[i] = old[i] = a.lerp(b, i / (double) (points - 1));
            segment = a.distanceTo(b) / (points - 1);
        }

        int stage() {
            int left = life - age;
            return left >= DISSOLVE ? 0 : 1 + (DISSOLVE - left) * 4 / DISSOLVE;
        }
    }

    private static final List<Rope> LOOSE = new ArrayList<>();
    private static final Map<UUID, Rope> HELD = new HashMap<>(); // swinging or barrier tether

    public static void clear() {
        LOOSE.clear();
        HELD.clear();
    }

    public static void shoot(int shooter, Vec3 to, boolean right) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(shooter) instanceof Player player)) return;
        Rope r = new Rope(Hands.world(player, right, 1f), to, 9);
        r.holder = shooter;
        r.right = right;
        r.end = to;
        r.flight = 3;
        r.width = 0.13;
        r.life = 70;
        LOOSE.add(r);
    }

    public static void bit(Vec3 at, Vec3 velocity) {
        if (LOOSE.size() > 250) return;
        Rope r = new Rope(at, at.add(rand(0.12), rand(0.12), rand(0.12)), 2);
        for (int i = 0; i < r.old.length; i++) r.old[i] = r.now[i].subtract(velocity).add(rand(0.04), rand(0.03), rand(0.04));
        r.width = 0.08 + RANDOM.nextDouble() * 0.07;
        r.life = 30 + RANDOM.nextInt(35);
        LOOSE.add(r);
    }

    private static double rand(double size) {
        return (RANDOM.nextDouble() - 0.5) * 2 * size;
    }

    public static void crumble(Barrier b) {
        for (int i = 0; i < 45; i++) {
            bit(b.a().lerp(b.b(), RANDOM.nextDouble()).add(b.side().scale(rand(Barrier.HALF))), Vec3.ZERO);
        }
    }

    private static Vec3 heldPoint(Player p) {
        Vec3 swing = ClientData.SWINGS.get(p.getUUID());
        return swing != null ? swing : ClientData.TETHERS.get(p.getUUID());
    }

    public static void tick() {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;

        Set<UUID> active = new HashSet<>();
        for (Player p : level.players()) {
            Vec3 point = heldPoint(p);
            if (point == null) continue;
            active.add(p.getUUID());
            Rope r = HELD.get(p.getUUID());
            if (r != null && !r.end.equals(point)) {
                drop(r);
                r = null;
            }
            if (r == null) {
                r = new Rope(Hands.world(p, true, 1f), point, 14);
                r.holder = p.getId();
                r.pinEnd = true;
                r.end = point;
                HELD.put(p.getUUID(), r);
            }
            Vec3 hand = Hands.world(p, true, 1f);
            boolean swinging = ClientData.SWINGS.containsKey(p.getUUID());
            r.segment = hand.distanceTo(point) / (r.now.length - 1) * (swinging ? 1.01 : 1.06);
            r.old[0] = r.now[0];
            r.now[0] = hand;
            simulate(level, r, true, true);
        }
        Iterator<Map.Entry<UUID, Rope>> it = HELD.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (!active.contains(entry.getKey())) {
                drop(entry.getValue());
                it.remove();
            }
        }

        List<Vec3> crumbs = new ArrayList<>();
        LOOSE.removeIf(r -> {
            r.age++;
            if (r.holder != null && r.age <= r.flight) {
                if (level.getEntity(r.holder) instanceof Player p) {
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
                if (level.getEntity(r.holder) instanceof Player p) r.now[0] = Hands.world(p, r.right, 1f);
                r.pinEnd = true;
            } else if (r.flight > 0) {
                r.pinEnd = r.age < 22;
            }
            simulate(level, r, r.holder != null, r.pinEnd);
            // Flakes fall off while a long web dissolves
            if (r.now.length > 2 && r.stage() > 1 && RANDOM.nextInt(12) == 0) {
                crumbs.add(r.now[RANDOM.nextInt(r.now.length)]);
            }
            return r.age >= r.life;
        });
        for (Vec3 at : crumbs) bit(at, Vec3.ZERO);
    }

    /** Let go: the rope stays stuck at the far end, swings, then dissolves. */
    private static void drop(Rope r) {
        r.holder = null;
        r.age = 0;
        r.life = 70;
        LOOSE.add(r);
    }

    private static void simulate(Level level, Rope r, boolean pinStart, boolean pinEnd) {
        int n = r.now.length;
        for (int i = pinStart ? 1 : 0; i < (pinEnd ? n - 1 : n); i++) {
            Vec3 v = r.now[i].subtract(r.old[i]).scale(0.93);
            r.old[i] = r.now[i];
            Vec3 next = r.now[i].add(v).add(0, -0.05, 0);
            BlockPos pos = BlockPos.containing(next);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                next = r.now[i];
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

    public static void render(PoseStack pose, MultiBufferSource buffers, float partial) {
        for (Rope r : HELD.values()) draw(pose, buffers, r, partial);
        for (Rope r : LOOSE) draw(pose, buffers, r, partial);
    }

    private static void draw(PoseStack pose, MultiBufferSource buffers, Rope r, float partial) {
        Minecraft mc = Minecraft.getInstance();
        int stage = r.stage();
        VertexConsumer out = Quads.rope(buffers, stage);
        Vec3 previous = r.old[0].lerp(r.now[0], partial);
        if (r.holder != null && mc.level.getEntity(r.holder) instanceof Player p) {
            previous = Hands.world(p, r.right, partial);
        }
        double width = r.width * (1 - stage * 0.1);
        int light = 0x00D000F0;
        for (int i = 1; i < r.now.length; i++) {
            Vec3 next = r.old[i].lerp(r.now[i], partial);
            Vec3 from = previous;
            // thinner near your own eyes so it never fills the screen
            double near = Math.min(1, 0.25 + from.lerp(next, 0.5).distanceTo(mc.gameRenderer.getMainCamera().getPosition()) * 0.3);
            Quads.beam(pose, out, from, next, width * near, light);
            if (r.now.length > 2 && i < r.now.length - 1 && i % 3 == 0) Quads.cube(pose, out, next, width * near * 1.5, light);
            previous = next;
        }
        if (r.pinEnd && r.age >= r.flight && r.now.length > 2) splat(pose, out, r.end, width, light);
    }

    /** Chunky blob where a web sticks. */
    private static void splat(PoseStack pose, VertexConsumer out, Vec3 at, double width, int light) {
        Quads.cube(pose, out, at, width * 2.2, light);
        for (int i = 0; i < 6; i++) {
            Vec3 arm = new Vec3(i < 2 ? (i * 2 - 1) : 0, i == 2 || i == 3 ? (i - 2) * 2 - 1 : 0, i > 3 ? (i - 4) * 2 - 1 : 0);
            Quads.beam(pose, out, at, at.add(arm.scale(0.4)), width * 0.7, light);
        }
    }
}
