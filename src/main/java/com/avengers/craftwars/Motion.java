package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/** Whole-body movement: leaning with the web, running sideways on walls, flips and camera feel. */
public final class Motion {
    private static final class State {
        Vec3 up = new Vec3(0, 1, 0), oldUp = up;
        boolean swinging, wall;
        int flipStart = -100;
        float speed, oldSpeed;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    /** Field of view the world was last drawn with. */
    public static double worldFov = 70;

    private static State of(Player p) {
        return STATES.computeIfAbsent(p.getUUID(), id -> new State());
    }

    public static void clear() {
        STATES.clear();
    }

    /** Direction pointing away from a wall the player is beside, or null. */
    public static Vec3 wallNormal(Player p) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (!p.level().noCollision(p, p.getBoundingBox().deflate(0, 0.2, 0).move(d.getStepX() * 0.35, 0, d.getStepZ() * 0.35))) {
                return new Vec3(-d.getStepX(), 0, -d.getStepZ());
            }
        }
        return null;
    }

    public static void tick(Iterable<AbstractClientPlayer> players) {
        for (AbstractClientPlayer p : players) {
            State s = of(p);
            s.oldUp = s.up;
            s.oldSpeed = s.speed;
            Vec3 anchor = ClientData.SWINGS.get(p.getUUID());
            Vec3 v = p.position().subtract(p.xo, p.yo, p.zo);
            Vec3 target = new Vec3(0, 1, 0);
            s.wall = false;
            if (anchor != null) {
                Vec3 normal = p.onGround() ? null : wallNormal(p);
                if (normal != null) { // feet on the wall, body sideways
                    s.wall = true;
                    target = normal.add(0, 0.3, 0).normalize();
                } else {
                    Vec3 d = anchor.subtract(p.position().add(0, 0.9, 0)).normalize();
                    target = new Vec3(d.x, Math.max(d.y, 0.3), d.z).normalize();
                }
                if (v.horizontalDistanceSqr() > 0.01) {
                    p.yBodyRot = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
                }
            } else if (s.swinging && v.y > 0.15 && !p.onGround()) {
                s.flipStart = ClientData.ticks;
            }
            s.swinging = anchor != null;
            s.up = s.up.lerp(target, 0.3).normalize();
            float speed = anchor != null ? (float) Math.min(v.length(), 1.6) : 0;
            s.speed += (speed - s.speed) * 0.2f;
        }
    }

    public static boolean onWall(Player p) {
        return of(p).wall;
    }

    /** Rotation of the whole body around its middle. */
    public static Quaternionf tilt(Player p, float partial) {
        State s = of(p);
        Vec3 up = s.oldUp.lerp(s.up, partial).normalize();
        Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up.toVector3f());
        float t = (ClientData.ticks - s.flipStart + partial) / 14f;
        float roll = ClientEvents.rollProgress(p, partial);
        if (roll >= 0) t = roll; // landing roll
        ClientData.Emote emote = ClientData.EMOTES.get(p.getUUID());
        if (emote != null && emote.id() == Emotes.HANG) { // upside down, swaying a little
            Vec3 f = Vec3.directionFromRotation(0, p.yBodyRot);
            float sway = Mth.sin((ClientData.ticks + partial) * 0.06f) * 0.07f;
            float turn = Math.min(1, (ClientData.ticks - emote.start() + partial) / 10f);
            return new Quaternionf().rotationAxis(Mth.PI * turn + sway, (float) f.x, 0, (float) f.z);
        }
        if (t >= 0 && t < 1) { // somersault
            float ease = t * t * (3 - 2 * t);
            Vec3 f = Vec3.directionFromRotation(0, p.yBodyRot);
            q.premul(new Quaternionf().rotationAxis(ease * Mth.TWO_PI, (float) f.z, 0, (float) -f.x));
        }
        return q;
    }

    public static float speed(Player p, float partial) {
        State s = of(p);
        return Mth.lerp(partial, s.oldSpeed, s.speed);
    }

    /**
     * How your head is turned by the body: {pitch, roll} in degrees. The camera copies it.
     */
    public static float[] camera(float partial) {
        Minecraft mc = Minecraft.getInstance();
        float[] out = {0, 0};
        if (mc.player == null || mc.getCameraEntity() != mc.player || !mc.options.getCameraType().isFirstPerson()) return out;
        State s = of(mc.player);
        Vec3 up = s.oldUp.lerp(s.up, partial);
        Vec3 f = Vec3.directionFromRotation(0, mc.player.getViewYRot(partial));
        double side = up.x * -f.z + up.z * f.x;
        double forward = up.x * f.x + up.z * f.z;
        out[0] = (float) Mth.clamp(forward * 28, -25, 25);
        out[1] = (float) Mth.clamp(side * (s.wall ? 45 : 32), -38, 38);

        float flip = (ClientData.ticks - s.flipStart + partial) / 14f;
        float roll = ClientEvents.rollProgress(mc.player, partial);
        float t = roll >= 0 ? roll : flip;
        if (t >= 0 && t < 1) {
            out[0] += Cam.spin ? t * t * (3 - 2 * t) * 360 : (float) Math.sin(Math.PI * t) * 30;
        }
        return out;
    }
}
