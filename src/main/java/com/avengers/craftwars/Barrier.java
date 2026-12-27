package com.avengers.craftwars;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An elastic web net between two points. Used by both server (mobs) and client (your player). */
public record Barrier(int id, Vec3 a, Vec3 b, Vec3 side) {
    public static final double HALF = 1.5, MAX_STRETCH = 0.9;

    public Vec3 normal() {
        return b.subtract(a).cross(side).normalize();
    }

    public AABB bounds() {
        return new AABB(a, b).inflate(HALF + 1);
    }

    public void push(Entity e) {
        Vec3 along = b.subtract(a);
        double len = along.length();
        if (len < 0.1) return;
        Vec3 n = normal();
        Vec3 centre = e.getBoundingBox().getCenter();
        Vec3 rel = centre.subtract(a);
        double radius = e.getBbWidth() / 2;
        double s = rel.dot(along) / (len * len);
        double t = rel.dot(side);
        if (s < -radius / len || s > 1 + radius / len || Math.abs(t) > HALF + e.getBbHeight() / 2) return;

        double now = rel.dot(n);
        double before = now - e.position().subtract(e.xo, e.yo, e.zo).dot(n);
        double sign = Math.signum(Math.abs(before) > 0.01 ? before : now);
        if (sign == 0) sign = 1;
        Vec3 out = n.scale(sign);
        double depth = radius + 0.1 - now * sign;
        if (depth <= 0 || Math.abs(now) > 3) return;

        Vec3 v = e.getDeltaMovement();
        double inward = v.dot(out);
        v = v.add(out.scale(Math.min(depth * 0.13, 0.35)));      // springy stretch
        if (inward < 0) v = v.subtract(out.scale(inward * 0.35));
        if (depth > MAX_STRETCH) {                               // fully stretched: solid
            Vec3 fix = out.scale(depth - MAX_STRETCH);
            e.setPos(e.getX() + fix.x, e.getY() + fix.y, e.getZ() + fix.z);
            if (inward < 0) v = v.subtract(out.scale(v.dot(out))).add(out.scale(0.1));
        }
        e.setDeltaMovement(v);
    }
}
