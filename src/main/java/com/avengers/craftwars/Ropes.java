package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
        Vec3 wall;               // which way the surface at the far end faces, if it hit one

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

    private static final Map<Integer, Rope> LEADS = new HashMap<>(); // cocooned creature -> web lead

    public static void clear() {
        LEADS.clear();
        LOOSE.clear();
        HELD.clear();
    }

    public static void shoot(int shooter, Vec3 to, boolean right) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !(mc.level.getEntity(shooter) instanceof Player player)) return;
        Vec3 start = Hands.world(player, right, 1f);
        Rope r = new Rope(start, to, joints(start.distanceTo(to)));
        r.holder = shooter;
        r.right = right;
        r.end = to;
        r.flight = 3;
        r.width = 0.13;
        r.wall = surface(mc.level, to);
        r.life = 70;
        ClientData.Act act = ClientData.act(player);
        if (act != null && act.type() == Abilities.ANIM_COCOON) { // quick clean zips
            r.life = 14;
            r.width = 0.09;
            r.wall = null;
        }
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

    /** The direction a block surface at this point faces, or null if there is no block. */
    public static Vec3 surface(Level level, Vec3 at) {
        for (Direction d : Direction.values()) {
            Vec3 step = new Vec3(d.getStepX(), d.getStepY(), d.getStepZ()).scale(0.03);
            if (solid(level, at.subtract(step)) && !solid(level, at.add(step))) {
                return new Vec3(d.getStepX(), d.getStepY(), d.getStepZ());
            }
        }
        return null;
    }

    private static boolean solid(Level level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        return level.getBlockState(pos).getCollisionShape(level, pos).toAabbs().stream()
                .anyMatch(box -> box.move(pos).contains(at));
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
                Vec3 start = Hands.world(p, true, 1f);
                r = new Rope(start, point, joints(start.distanceTo(point)));
                whip(r, 0.16);
                r.holder = p.getId();
                r.pinEnd = true;
                r.end = point;
                r.wall = surface(level, point);
                HELD.put(p.getUUID(), r);
            }
            Vec3 hand = Hands.world(p, true, 1f);
            boolean swinging = ClientData.SWINGS.containsKey(p.getUUID());
            r.segment = hand.distanceTo(point) / (r.now.length - 1) * (swinging ? 1.025 : 1.08);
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

        for (var lead : ClientData.LEASHED.entrySet()) {
            Entity mob = level.getEntity(lead.getKey());
            Player p = level.getPlayerByUUID(lead.getValue());
            if (mob == null || p == null) continue;
            boolean main = Hands.mainRight(p);
            Vec3 hand = Hands.world(p, main, 1f);
            Vec3 knot = mob.position().add(0, mob.getBbHeight() * 0.65, 0);
            Rope r = LEADS.get(lead.getKey());
            if (r == null) {
                r = new Rope(hand, knot, 14);
                whip(r, 0.12);
                r.holder = p.getId();
                r.right = main;
                r.pinEnd = true;
                LEADS.put(lead.getKey(), r);
            }
            r.end = knot;
            r.segment = hand.distanceTo(knot) * 1.01 / (r.now.length - 1);
            r.old[0] = r.now[0];
            r.now[0] = hand;
            simulate(level, r, true, true);
        }
        Iterator<Map.Entry<Integer, Rope>> leads = LEADS.entrySet().iterator();
        while (leads.hasNext()) {
            var entry = leads.next();
            if (!ClientData.LEASHED.containsKey(entry.getKey())) {
                drop(entry.getValue());
                entry.getValue().pinEnd = false; // nothing stays stuck to the creature
                entry.getValue().life = 30;
                leads.remove();
            }
        }

        List<Vec3> crumbs = new ArrayList<>();
        LOOSE.removeIf(r -> {
            r.age++;
            if (r.holder != null && r.age <= r.flight) {
                if (level.getEntity(r.holder) instanceof Player p) {
                    Vec3 from = Hands.world(p, r.right, 1f);
                    Vec3 tip = from.lerp(r.end, r.age / (double) r.flight);
                    Vec3 side = sideways(tip.subtract(from));
                    double loose = 1 - r.age / (double) (r.flight + 1);
                    for (int i = 0; i < r.now.length; i++) {
                        double s = i / (double) (r.now.length - 1);
                        r.old[i] = r.now[i];
                        // the web ripples as it flies out
                        r.now[i] = from.lerp(tip, s).add(side.scale(Math.sin(s * Math.PI * 3 + r.age) * 0.35 * loose))
                                .add(0, Math.sin(s * Math.PI) * 0.25 * loose, 0);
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

    private static int joints(double length) {
        return (int) Math.max(8, Math.min(30, length * 1.7));
    }

    private static Vec3 sideways(Vec3 along) {
        Vec3 side = along.cross(new Vec3(0, 1, 0));
        return side.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : side.normalize();
    }

    /** Sets the rope waving, so it wobbles and settles. */
    private static void whip(Rope r, double strength) {
        int n = r.now.length;
        Vec3 side = sideways(r.now[n - 1].subtract(r.now[0]));
        for (int i = 1; i < n - 1; i++) {
            r.old[i] = r.now[i].subtract(side.scale(Math.sin(i * Math.PI * 3 / (n - 1)) * strength));
        }
    }

    private static void simulate(Level level, Rope r, boolean pinStart, boolean pinEnd) {
        int n = r.now.length;
        int first = pinStart ? 1 : 0, last = pinEnd ? n - 1 : n;
        for (int i = first; i < last; i++) {
            Vec3 v = r.now[i].subtract(r.old[i]).scale(0.93).add(0, -0.05, 0);
            r.old[i] = r.now[i];
            // small steps, so a fast web cannot jump through a block
            int steps = 1 + (int) (v.length() / 0.2);
            Vec3 at = r.now[i];
            for (int k = 0; k < steps && k < 12; k++) {
                Vec3 next = at.add(v.scale(1.0 / steps));
                Vec3 out = pushOut(level, next);
                if (out != null) { // slide along the surface, losing speed to friction
                    r.old[i] = out.subtract(out.subtract(r.old[i]).scale(0.3));
                    at = out;
                    break;
                }
                at = next;
            }
            r.now[i] = at;
        }
        if (pinEnd) { // remember the last spot too, or the end is drawn stretched back to where it began
            r.old[n - 1] = r.now[n - 1];
            r.now[n - 1] = r.end;
        }
        for (int pass = 0; pass < 6; pass++) {
            for (int i = 0; i < n - 1; i++) {
                Vec3 d = r.now[i + 1].subtract(r.now[i]);
                double len = d.length();
                if (len < 1.0E-5) continue;
                boolean fixA = pinStart && i == 0, fixB = pinEnd && i == n - 2;
                Vec3 fix = d.scale((len - r.segment) / len);
                if (!fixA) r.now[i] = r.now[i].add(fix.scale(fixB ? 1 : 0.5));
                if (!fixB) r.now[i + 1] = r.now[i + 1].subtract(fix.scale(fixA ? 1 : 0.5));
            }
            if (pass % 2 == 1) collide(level, r, first, last);
        }
        collide(level, r, first, last);
    }

    /** Keeps both the joints and the stretches between them out of blocks, so webs drape over edges. */
    private static void collide(Level level, Rope r, int first, int last) {
        for (int i = first; i < last; i++) {
            Vec3 out = pushOut(level, r.now[i]);
            if (out != null) r.now[i] = out;
        }
        for (int i = 0; i < r.now.length - 1; i++) {
            Vec3 middle = r.now[i].lerp(r.now[i + 1], 0.5);
            Vec3 out = pushOut(level, middle);
            if (out == null) continue;
            Vec3 move = out.subtract(middle);
            if (i >= first && i < last) r.now[i] = r.now[i].add(move);
            if (i + 1 >= first && i + 1 < last) r.now[i + 1] = r.now[i + 1].add(move);
        }
    }

    /** If the point is inside a block, the nearest open spot on its surface; otherwise null. */
    private static Vec3 pushOut(Level level, Vec3 at) {
        BlockPos pos = BlockPos.containing(at);
        for (var shape : level.getBlockState(pos).getCollisionShape(level, pos).toAabbs()) {
            var box = shape.move(pos).inflate(0.03);
            if (!box.contains(at)) continue;
            Vec3[] exits = {new Vec3(at.x, box.maxY + 0.01, at.z), new Vec3(box.minX - 0.01, at.y, at.z),
                    new Vec3(box.maxX + 0.01, at.y, at.z), new Vec3(at.x, at.y, box.minZ - 0.01),
                    new Vec3(at.x, at.y, box.maxZ + 0.01), new Vec3(at.x, box.minY - 0.01, at.z)};
            Vec3 best = null;
            for (Vec3 exit : exits) {
                if (solid(level, exit)) continue;
                if (best == null || exit.distanceToSqr(at) < best.distanceToSqr(at)) best = exit;
            }
            return best;
        }
        return null;
    }

    public static void render(PoseStack pose, MultiBufferSource buffers, float partial) {
        for (Rope r : HELD.values()) draw(pose, buffers, r, partial);
        for (Rope r : LEADS.values()) draw(pose, buffers, r, partial);
        for (Rope r : LOOSE) draw(pose, buffers, r, partial);
    }

    private static void draw(PoseStack pose, MultiBufferSource buffers, Rope r, float partial) {
        Minecraft mc = Minecraft.getInstance();
        int stage = r.stage();
        double width = r.width * (1 - stage * 0.1);
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3[] points = new Vec3[r.now.length];
        double[] widths = new double[r.now.length];
        for (int i = 0; i < points.length; i++) {
            points[i] = r.old[i].lerp(r.now[i], partial);
            if (i == 0 && r.holder != null && mc.level.getEntity(r.holder) instanceof Player p) {
                points[i] = Hands.world(p, r.right, partial);
            }
            // thinner near your own eyes so it never fills the screen
            widths[i] = width * Math.min(1, 0.25 + points[i].distanceTo(eye) * 0.3);
        }
        Quads.tube(pose, Quads.rope(buffers, stage), points, widths);
        if (r.wall != null && r.age >= r.flight) Quads.splat(pose, buffers, r.end, r.wall, 0.8, stage);
    }
}
