package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.thormod.deadpool.Injury.Parts;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Small Verlet ragdoll: points joined by sticks, falling and colliding with blocks. */
public final class Ragdoll {
    // body point indices
    private static final int NECK = 0, HIP = 1, TOP = 2, RS = 3, LS = 4, RE = 5, LE = 6, RH = 7, LH = 8,
            RP = 9, LP = 10, RK = 11, LK = 12, RF = 13, LF = 14;

    private record Stick(int a, int b, double length, double stiffness) {
    }

    private final Vec3[] pos;
    private final Vec3[] old;
    private final Vec3[] last; // previous tick, for smooth rendering
    private final List<Stick> sticks = new ArrayList<>();

    private Ragdoll(Vec3[] start, Vec3 velocity) {
        pos = start.clone();
        old = new Vec3[start.length];
        last = start.clone();
        for (int i = 0; i < start.length; i++) old[i] = start[i].subtract(velocity);
    }

    private void stick(int a, int b, double stiffness) {
        sticks.add(new Stick(a, b, pos[a].distanceTo(pos[b]), stiffness));
    }

    /** A standing body at {@code feet} facing {@code yaw}, thrown with {@code velocity}. */
    public static Ragdoll body(Vec3 feet, float yaw, Vec3 velocity) {
        Vec3 r = Vec3.directionFromRotation(0, yaw + 90);
        double[][] layout = { // side, height
                {0, 1.4}, {0, 0.72}, {0, 1.85}, {0.3, 1.38}, {-0.3, 1.38}, {0.36, 1.08}, {-0.36, 1.08},
                {0.4, 0.75}, {-0.4, 0.75}, {0.13, 0.72}, {-0.13, 0.72}, {0.14, 0.38}, {-0.14, 0.38},
                {0.15, 0.12}, {-0.15, 0.12}};
        Vec3[] points = new Vec3[layout.length];
        for (int i = 0; i < layout.length; i++) {
            points[i] = feet.add(r.scale(layout[i][0])).add(0, layout[i][1], 0);
        }
        Ragdoll d = new Ragdoll(points, velocity);
        // the upper body topples first
        for (int i : new int[]{NECK, TOP, RS, LS}) d.old[i] = d.old[i].subtract(velocity.scale(0.8));
        int[][] bones = {{NECK, HIP}, {NECK, TOP}, {NECK, RS}, {NECK, LS}, {RS, LS}, {RS, HIP}, {LS, HIP},
                {HIP, RP}, {HIP, LP}, {RP, LP}, {NECK, RP}, {NECK, LP}, {RS, RE}, {RE, RH}, {LS, LE}, {LE, LH},
                {RP, RK}, {RK, RF}, {LP, LK}, {LK, LF}};
        for (int[] b : bones) d.stick(b[0], b[1], 1);
        // soft braces stop joints folding through themselves
        for (int[] b : new int[][]{{TOP, RS}, {TOP, LS}, {TOP, HIP}, {RS, RH}, {LS, LH}, {RP, RF}, {LP, LF},
                {RK, LK}}) {
            d.stick(b[0], b[1], 0.08);
        }
        return d;
    }

    /** One severed part: two or three points in a chain. */
    public static Ragdoll piece(int part, Vec3 at, float yaw, Vec3 velocity) {
        Vec3 down = new Vec3(0, -1, 0);
        Vec3 tilt = Vec3.directionFromRotation(0, yaw + 90).scale(0.12);
        Vec3[] points = part == Parts.HEAD
                ? new Vec3[]{at.add(0, -0.23, 0), at.add(tilt).add(0, 0.23, 0)}
                : new Vec3[]{at.add(0, 0.34, 0), at.add(tilt), at.add(down.scale(0.34))};
        Ragdoll d = new Ragdoll(points, velocity);
        d.old[0] = d.old[0].subtract(tilt.scale(0.6)); // a little spin
        for (int i = 0; i + 1 < points.length; i++) d.stick(i, i + 1, 1);
        if (points.length == 3) d.stick(0, 2, 0.15);
        return d;
    }

    public void tick(Level level) {
        for (int i = 0; i < pos.length; i++) {
            last[i] = pos[i];
            Vec3 velocity = pos[i].subtract(old[i]).scale(0.98);
            old[i] = pos[i];
            pos[i] = pos[i].add(velocity).add(0, -0.045, 0);
        }
        for (int pass = 0; pass < 6; pass++) {
            for (Stick s : sticks) {
                Vec3 delta = pos[s.b()].subtract(pos[s.a()]);
                double length = delta.length();
                if (length < 1.0E-5) continue;
                Vec3 fix = delta.scale((length - s.length()) / length * 0.5 * s.stiffness());
                pos[s.a()] = pos[s.a()].add(fix);
                pos[s.b()] = pos[s.b()].subtract(fix);
            }
            for (int i = 0; i < pos.length; i++) collide(level, i);
        }
    }

    private void collide(Level level, int i) {
        if (!solid(level, pos[i])) return;
        Vec3 o = old[i], p = pos[i];
        Vec3 up = new Vec3(p.x, Math.max(p.y, o.y), p.z);
        if (!solid(level, up)) { // landed: keep sliding a little, with friction
            pos[i] = up;
            old[i] = new Vec3(p.x - (p.x - o.x) * 0.6, up.y, p.z - (p.z - o.z) * 0.6);
        } else if (!solid(level, o)) {
            pos[i] = o;
            old[i] = o;
        } else { // already buried: ease it out upward
            pos[i] = o.add(0, 0.06, 0);
            old[i] = pos[i];
        }
    }

    private static boolean solid(Level level, Vec3 p) {
        double y = p.y - 0.09; // body thickness
        BlockPos block = BlockPos.containing(p.x, y, p.z);
        BlockState state = level.getBlockState(block);
        if (state.isAir()) return false;
        for (AABB box : state.getCollisionShape(level, block).toAabbs()) {
            if (box.contains(p.x - block.getX(), y - block.getY(), p.z - block.getZ())) return true;
        }
        return false;
    }

    /** Drags the body after its player if they get moved (water, pistons). */
    public void follow(Vec3 feet) {
        Vec3 target = feet.add(0, 0.2, 0);
        Vec3 delta = target.subtract(pos[HIP]);
        if (delta.horizontalDistance() > 0.7 || Math.abs(delta.y) > 2) {
            for (int i = 0; i < pos.length; i++) {
                pos[i] = pos[i].add(delta.scale(0.15));
                old[i] = old[i].add(delta.scale(0.12));
            }
        }
    }

    private Vec3 at(int i, float partial) {
        return last[i].lerp(pos[i], partial);
    }

    public Vec3 centre(float partial) {
        return at(0, partial).add(at(pos.length - 1, partial)).scale(0.5);
    }

    /** Draws a severed part. The stack is at world position {@code origin}. */
    public void drawPiece(PoseStack stack, Rig.Skin skin, int part, Vec3 origin, float partial) {
        Vec3 side = new Vec3(1, 0, 0);
        if (part == Parts.HEAD) {
            Rig.bone(stack, skin, Rig.Bone.HEAD, at(0, partial).subtract(origin), at(1, partial).subtract(origin),
                    side, 1);
            return;
        }
        Rig.Bone upper = part == Parts.RIGHT_ARM ? Rig.Bone.RIGHT_UPPER_ARM
                : part == Parts.LEFT_ARM ? Rig.Bone.LEFT_UPPER_ARM
                : part == Parts.RIGHT_LEG ? Rig.Bone.RIGHT_THIGH : Rig.Bone.LEFT_THIGH;
        Rig.bone(stack, skin, upper, at(0, partial).subtract(origin), at(1, partial).subtract(origin), side, 1);
        Rig.bone(stack, skin, upper.lower(), at(1, partial).subtract(origin), at(2, partial).subtract(origin), side, 1);
    }

    /**
     * Draws the whole body. {@code growth} is indexed head, rightArm, leftArm, rightLeg, leftLeg;
     * missing parts grow back out of the stumps.
     */
    public void drawBody(PoseStack stack, Rig.Skin skin, float[] growth, Vec3 origin, float partial) {
        Vec3[] p = new Vec3[pos.length];
        for (int i = 0; i < p.length; i++) p[i] = at(i, partial).subtract(origin);
        Vec3 side = p[LS].subtract(p[RS]);
        Rig.bone(stack, skin, Rig.Bone.TORSO, p[NECK], p[HIP], side, 1);
        Rig.bone(stack, skin, Rig.Bone.HEAD, p[NECK], p[TOP], side, growth[0]);
        limb(stack, skin, Rig.Bone.RIGHT_UPPER_ARM, p[RS], p[RE], p[RH], side, growth[1]);
        limb(stack, skin, Rig.Bone.LEFT_UPPER_ARM, p[LS], p[LE], p[LH], side, growth[2]);
        limb(stack, skin, Rig.Bone.RIGHT_THIGH, p[RP], p[RK], p[RF], side, growth[3]);
        limb(stack, skin, Rig.Bone.LEFT_THIGH, p[LP], p[LK], p[LF], side, growth[4]);
    }

    private static void limb(PoseStack stack, Rig.Skin skin, Rig.Bone upper, Vec3 a, Vec3 b, Vec3 c, Vec3 side,
                             float growth) {
        if (growth <= 0.02F) {
            Rig.stumpAt(stack, skin, a, b);
            return;
        }
        Vec3 knee = a.lerp(b, growth);
        Rig.bone(stack, skin, upper, a, b, side, growth);
        Rig.bone(stack, skin, upper.lower(), knee, knee.add(c.subtract(b).scale(growth)), side, growth);
    }
}
