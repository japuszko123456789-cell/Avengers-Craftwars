package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.*;

/** Iron Man on your screen: flying, the body lean that goes with it, and how far the suit has arrived. */
public final class IronClient {
    private static final class State {
        Vec3 lean = new Vec3(0, 1, 0), oldLean = lean;
        float fast, oldFast;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static Vec3 velocity = Vec3.ZERO;
    private static boolean wasFlying;
    private static double falling; // highest point since the thrusters went off

    public static void clear() {
        STATES.clear();
        velocity = Vec3.ZERO;
        wasFlying = false;
    }

    private static State of(Player p) {
        return STATES.computeIfAbsent(p.getUUID(), id -> new State());
    }

    public static boolean airborne(Player p) {
        return Power.flying(p) && !p.onGround() && !p.isPassenger();
    }

    /** 0 hovering, 1 at full speed. */
    public static float fast(Player p, float partial) {
        State s = of(p);
        return Mth.lerp(partial, s.oldFast, s.fast);
    }

    /** How the body leans into the flight, like in the films: upright to hover, flat out at speed. */
    public static Quaternionf tilt(Player p, float partial) {
        State s = of(p);
        Vec3 up = s.oldLean.lerp(s.lean, partial).normalize();
        return new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up.toVector3f());
    }

    /** Angle of the lean from upright, in radians. */
    public static float leanAngle(Player p, float partial) {
        State s = of(p);
        return (float) Math.acos(Mth.clamp(s.oldLean.lerp(s.lean, partial).normalize().y, -1, 1));
    }

    public static void tick(Iterable<AbstractClientPlayer> players) {
        ClientData.ZAPS.removeIf(z -> ClientData.ticks - z.start() > 4);
        for (AbstractClientPlayer p : players) {
            State s = of(p);
            s.oldLean = s.lean;
            s.oldFast = s.fast;
            Vec3 v = p.position().subtract(p.xo, p.yo, p.zo);
            Vec3 lean = new Vec3(0, 1, 0);
            float fast = 0;
            if (airborne(p)) {
                double speed = v.length();
                fast = (float) Mth.clamp((speed - 0.25) / 0.8, 0, 1);
                if (fast > 0) {
                    Vec3 dir = v.normalize();
                    // never quite upside down
                    dir = new Vec3(dir.x, Math.max(dir.y, -0.75), dir.z).normalize();
                    lean = lean.scale(1 - fast * 0.95).add(dir.scale(fast * 0.95)).normalize();
                    if (v.horizontalDistanceSqr() > 0.04) {
                        p.yBodyRot = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
                    }
                }
                if (ClientData.ticks % 3 == 0 && fast > 0.5f) { // a faint trail at speed
                    Vec3 at = p.position().add(0, 0.6, 0).subtract(v.scale(1.5));
                    p.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 0, 0, 0);
                }
            }
            s.lean = s.lean.lerp(lean, 0.25).normalize();
            s.fast += (fast - s.fast) * 0.25f;
        }
    }

    /** Your own flight. Looking and W flies there; Space and Shift go up and down; Sprint boosts. */
    public static void fly(Minecraft mc, LocalPlayer player) {
        if (!Power.flying(player) || player.isPassenger() || player.getAbilities().flying) {
            if (wasFlying) {
                wasFlying = false;
                falling = player.getY();
            }
            land(player);
            return;
        }
        if (!wasFlying) { // take off
            wasFlying = true;
            velocity = new Vec3(0, player.onGround() ? 0.75 : Math.max(0.1, player.getDeltaMovement().y), 0);
        }
        falling = -1.0E9;
        boolean free = mc.screen == null;
        double forward = free && mc.options.keyUp.isDown() ? 1 : free && mc.options.keyDown.isDown() ? -0.5 : 0;
        double side = free ? (mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0) : 0;
        double up = free ? (mc.options.keyJump.isDown() ? 1 : 0) - (mc.options.keyShift.isDown() ? 1 : 0) : 0;
        boolean boost = free && forward > 0 && (mc.options.keySprint.isDown() || player.isSprinting());

        Vec3 look = player.getLookAngle();
        Vec3 left = Vec3.directionFromRotation(0, player.getYRot() - 90);
        Vec3 want = look.scale(forward * (boost ? 1.8 : 0.75)).add(left.scale(side * 0.45)).add(0, up * 0.5, 0);
        velocity = velocity.lerp(want, boost ? 0.08 : 0.14); // heavy, so it drifts into turns
        if (want.lengthSqr() == 0) velocity = velocity.add(0, Math.sin(ClientData.ticks * 0.12) * 0.004, 0);

        if (player.horizontalCollision) velocity = new Vec3(velocity.x * 0.4, velocity.y, velocity.z * 0.4);
        if (player.verticalCollision && (player.onGround() ? velocity.y < 0 : velocity.y > 0)) {
            velocity = new Vec3(velocity.x, 0, velocity.z);
        }
        player.setDeltaMovement(velocity);
        player.fallDistance = 0;
    }

    /** Drop from high up with the thrusters off and you land like a hero. */
    private static void land(LocalPlayer player) {
        if (falling < -1.0E8) return;
        if (!player.onGround()) {
            falling = Math.max(falling, player.getY());
            return;
        }
        if (falling - player.getY() >= 4 && Power.suited(player)) {
            ClientData.ANIMS.put(player.getId(), new ClientData.Act(Abilities.ANIM_LAND, ClientData.ticks, 18));
            Network.send(new Network.Roll());
            for (int i = 0; i < 30; i++) {
                double a = i * Math.PI / 15;
                player.level().addParticle(ParticleTypes.CLOUD, player.getX() + Math.cos(a) * 0.6, player.getY() + 0.1,
                        player.getZ() + Math.sin(a) * 0.6, Math.cos(a) * 0.2, 0.02, Math.sin(a) * 0.2);
            }
        }
        falling = -1.0E9;
    }

    /**
     * How far each suit piece has got (0 not there, 1 locked on), in the order right arm, left arm,
     * right leg, left leg, chest, helmet. Null when no piece is on its way in or out.
     */
    public static float[] pieces(Player p, float partial) {
        ClientData.Act act = ClientData.act(p);
        if (act == null) return null;
        float t = ClientData.ticks - act.start() + partial;
        float[] out = new float[6];
        if (act.type() == Abilities.ANIM_SUIT_UP && !Power.suited(p)) {
            for (int i = 0; i < 6; i++) {
                out[i] = Mth.clamp((t - IronMan.LEAVE[i]) / (IronMan.ARRIVE[i] - IronMan.LEAVE[i]), 0, 1);
            }
            return out;
        }
        if (act.type() == Abilities.ANIM_SUIT_DOWN && !Power.suited(p)) {
            for (int i = 0; i < 6; i++) out[i] = 1 - Mth.clamp((t - (5 - i) * 3) / 22f, 0, 1);
            return out;
        }
        return null;
    }

    /** 0 to 1 while a is rising to b, holds, then falls again from c to d. */
    public static float window(float t, float a, float b, float c, float d) {
        float k = Math.min(Mth.clamp((t - a) / (b - a), 0, 1), Mth.clamp((d - t) / (d - c), 0, 1));
        return k * k * (3 - 2 * k);
    }
}
