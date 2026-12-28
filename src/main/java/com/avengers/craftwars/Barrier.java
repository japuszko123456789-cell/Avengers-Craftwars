package com.avengers.craftwars;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** An elastic web net between two points. Used by both server (mobs) and client (your player). */
public record Barrier(int id, Vec3 a, Vec3 b, Vec3 side) {
    public static final double HALF = 1.5, MAX_STRETCH = 0.55;

    public static final int PUNCHES = 5;

    /** Distance along a look ray to where it crosses this web, or -1. */
    public double hit(Vec3 eye, Vec3 look, double reach) {
        Vec3 n = normal();
        double facing = look.dot(n);
        if (Math.abs(facing) < 1.0E-4) return -1;
        double t = a.subtract(eye).dot(n) / facing;
        if (t < 0 || t > reach) return -1;
        Vec3 rel = eye.add(look.scale(t)).subtract(a);
        Vec3 along = b.subtract(a);
        double s = rel.dot(along) / along.lengthSqr();
        return s >= 0 && s <= 1 && Math.abs(rel.dot(side)) <= HALF ? t : -1;
    }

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
        if (s < -radius / len || s > 1 + radius / len || Math.abs(t) > HALF + e.getBbHeight() / 2) {
            e.getPersistentData().remove("cw_side_" + id); // walked round it
            return;
        }

        // Remember which side the creature came from, so it can never slip through
        String key = "cw_side_" + id;
        CompoundTag data = e.getPersistentData();
        double now = rel.dot(n);
        double before = now - e.position().subtract(e.xo, e.yo, e.zo).dot(n);
        double touch = radius + 0.1;
        double sign = data.getDouble(key);
        if (sign == 0 || Math.abs(now) > 3) {
            sign = Math.signum(before != 0 ? before : now);
            if (sign == 0) sign = 1;
            data.putDouble(key, sign);
        }
        Vec3 out = n.scale(sign);
        Vec3 v = e.getDeltaMovement();
        double here = now * sign;
        double inward = v.dot(out);
        double depth = touch - here;
        if (Math.abs(now) > 3 || (depth <= 0 && here + inward >= touch - MAX_STRETCH)) return;

        if (depth > 0) {
            v = v.add(out.scale(Math.min(depth * 0.2, 0.3)));              // springy stretch
            if (inward < 0) v = v.subtract(out.scale(inward * 0.4));
        }
        double limit = touch - MAX_STRETCH;                                  // fully stretched: solid
        double coming = here + v.dot(out);
        if (coming < limit) v = v.add(out.scale(limit - coming));
        e.setDeltaMovement(v);
    }
}
