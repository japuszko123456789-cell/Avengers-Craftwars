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
    private static final int NECK = 0, HIP = 1, TOP = 2, RS = 3, LS = 4, RH = 5, LH = 6,
            RP = 7, LP = 8, RF = 9, LF = 10;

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
                {0, 1.4}, {0, 0.75}, {0, 1.85}, {0.3, 1.36}, {-0.3, 1.36}, {0.36, 0.72}, {-0.36, 0.72},
                {0.12, 0.75}, {-0.12, 0.75}, {0.14, 0.12}, {-0.14, 0.12}};
        Vec3[] points = new Vec3[layout.length];
        for (int i = 0; i < layout.length; i++) {
            points[i] = feet.add(r.scale(layout[i][0])).add(0, layout[i][1], 0);
        }
        Ragdoll d = new Ragdoll(points, velocity);
        // the upper body topples first
        for (int i : new int[]{NECK, TOP, RS, LS}) d.old[i] = d.old[i].subtract(velocity.scale(0.8));
        int[][] bones = {{NECK, HIP}, {NECK, TOP}, {NECK, RS}, {NECK, LS}, {RS, LS}, {RS, HIP}, {LS, HIP},
                {HIP, RP}, {HIP, LP}, {RP, LP}, {NECK, RP}, {NECK, LP}, {RS, RH}, {LS, LH}, {RP, RF}, {LP, LF}};
        for (int[] b : bones) d.stick(b[0], b[1], 1);
        // soft braces stop parts folding through each other
        for (int[] b : new int[][]{{TOP, RS}, {TOP, LS}, {TOP, HIP}, {RH, HIP}, {LH, HIP}, {RF, LF}}) {
            d.stick(b[0], b[1], 0.06);
        }
        return d;
    }

    /** One severed part: a single rigid stick. */
    public static Ragdoll piece(int part, Vec3 at, float yaw, Vec3 velocity) {
        Vec3 tilt = Vec3.directionFromRotation(0, yaw + 90).scale(0.1);
        double half = part == Parts.HEAD ? 0.23 : 0.33;
        Vec3[] points = {at.add(0, part == Parts.HEAD ? -half : half, 0),
                at.add(tilt).add(0, part == Parts.HEAD ? half : -half, 0)};
        Ragdoll d = new Ragdoll(points, velocity);
        d.old[0] = d.old[0].subtract(tilt.scale(0.6)); // a little spin
        d.stick(0, 1, 1);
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
        Rig.bone(stack, skin, Rig.boneOf(part), at(0, partial).subtract(origin), at(1, partial).subtract(origin),
                new Vec3(1, 0, 0), 1);
    }

    /** Draws the whole body. {@code growth} is indexed head, rightArm, leftArm, rightLeg, leftLeg. */
    public void drawBody(PoseStack stack, Rig.Skin skin, float[] growth, Vec3 origin, float partial) {
        Vec3[] p = new Vec3[pos.length];
        for (int i = 0; i < p.length; i++) p[i] = at(i, partial).subtract(origin);
        Vec3 side = p[LS].subtract(p[RS]);
        Rig.bone(stack, skin, Rig.Bone.TORSO, p[NECK], p[HIP], side, 1);
        Rig.bone(stack, skin, Rig.Bone.HEAD, p[NECK], p[TOP], side, growth[0]);
        Rig.bone(stack, skin, Rig.Bone.RIGHT_ARM, p[RS], p[RH], side, growth[1]);
        Rig.bone(stack, skin, Rig.Bone.LEFT_ARM, p[LS], p[LH], side, growth[2]);
        Rig.bone(stack, skin, Rig.Bone.RIGHT_LEG, p[RP], p[RF], side, growth[3]);
        Rig.bone(stack, skin, Rig.Bone.LEFT_LEG, p[LP], p[LF], side, growth[4]);
    }
}
