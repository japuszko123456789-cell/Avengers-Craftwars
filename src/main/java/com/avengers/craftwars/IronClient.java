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
        float bank, oldBank, yaw;
        JetSound[] jets;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static Vec3 velocity = Vec3.ZERO;
    private static boolean wasFlying;
    private static double falling; // highest point since the thrusters went off
    private static int airTime, cutOut; // ticks flying; ticks left waiting for the thrusters to stop
    private static final double TOO_LOW = 1.1;

    public static void clear() {
        STATES.clear();
        velocity = Vec3.ZERO;
        wasFlying = false;
        cutOut = 0;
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

    /** How the body leans into the flight: upright to hover, flat out at speed, rolling into turns. */
    public static Quaternionf tilt(Player p, float partial) {
        State s = of(p);
        Vec3 up = s.oldLean.lerp(s.lean, partial).normalize();
        Quaternionf q = new Quaternionf().rotationTo(new Vector3f(0, 1, 0), up.toVector3f());
        float bank = Mth.lerp(partial, s.oldBank, s.bank);
        if (Math.abs(bank) > 0.01f) {
            Vec3 ahead = Vec3.directionFromRotation(0, p.yBodyRot);
            q.premul(new Quaternionf().rotationAxis(bank, (float) ahead.x, 0, (float) ahead.z));
        }
        return q;
    }

    /** Angle of the lean from upright, in radians. */
    public static float leanAngle(Player p, float partial) {
        State s = of(p);
        return (float) Math.acos(Mth.clamp(s.oldLean.lerp(s.lean, partial).normalize().y, -1, 1));
    }

    public static void tick(Iterable<AbstractClientPlayer> players) {
        ClientData.ZAPS.removeIf(z -> ClientData.ticks - z.start() > 7);
        for (AbstractClientPlayer p : players) {
            State s = of(p);
            s.oldLean = s.lean;
            s.oldFast = s.fast;
            s.oldBank = s.bank;
            Vec3 v = p.position().subtract(p.xo, p.yo, p.zo);
            Vec3 lean = new Vec3(0, 1, 0);
            float fast = 0, bank = 0;
            float turn = Mth.wrapDegrees(p.getYRot() - s.yaw);
            s.yaw = p.getYRot();
            if (airborne(p)) {
                double forward = v.dot(Vec3.directionFromRotation(0, p.getYRot()));
                fast = (float) Mth.clamp((v.length() - 0.15) / 1.1, 0, 1);
                if (forward > -0.05 && v.length() > 0.15) {
                    Vec3 dir = v.normalize();
                    dir = new Vec3(dir.x, Math.max(dir.y, -0.75), dir.z).normalize(); // never quite upside down
                    float k = (float) Mth.clamp((v.length() - 0.15) / 0.75, 0, 1);
                    lean = lean.scale(1 - k * 0.95).add(dir.scale(k * 0.95)).normalize();
                    if (v.horizontalDistanceSqr() > 0.02) {
                        float heading = (float) Math.toDegrees(Math.atan2(-v.x, v.z));
                        p.yBodyRot += Mth.wrapDegrees(heading - p.yBodyRot);
                    }
                } else if (forward <= -0.05) { // lean back to brake
                    lean = lean.subtract(Vec3.directionFromRotation(0, p.getYRot()).scale(0.25)).normalize();
                }
                bank = Mth.clamp(turn * 0.07f, -0.7f, 0.7f) * fast;
                if (fast > 0.3f) sparks(p, v);
            }
            s.lean = s.lean.lerp(lean, 0.2).normalize();
            s.fast += (fast - s.fast) * 0.2f;
            s.bank += (bank - s.bank) * 0.2f;
            jets(p, s);
            landingEffects(p);
        }
    }

    private static void sparks(Player p, Vec3 v) {
        for (int i = 0; i < 2; i++) {
            Vec3 at = p.position().add(0, 0.7, 0).subtract(v.scale(1.1 + i * 0.4));
            p.level().addParticle(ParticleTypes.SOUL_FIRE_FLAME, at.x + (p.getRandom().nextDouble() - 0.5) * 0.25,
                    at.y + (p.getRandom().nextDouble() - 0.5) * 0.25, at.z + (p.getRandom().nextDouble() - 0.5) * 0.25,
                    -v.x * 0.1, -v.y * 0.1, -v.z * 0.1);
        }
    }

    private static void jets(Player p, State s) {
        if (!Power.flying(p)) {
            s.jets = null; // they fade out and stop on their own
        } else if (s.jets == null) {
            s.jets = new JetSound[]{new JetSound(p, Sounds.JET.get(), false), new JetSound(p, Sounds.FIRE.get(), true)};
            for (JetSound sound : s.jets) Minecraft.getInstance().getSoundManager().queueTickingSound(sound);
        }
    }

    /** The floor cracks up round a hero landing. */
    private static void landingEffects(Player p) {
        ClientData.Act act = ClientData.act(p);
        if (act == null || act.type() != Abilities.ANIM_LAND || ClientData.ticks - act.start() != 1) return;
        var below = p.level().getBlockState(p.blockPosition().below());
        var random = p.getRandom();
        for (int i = 0; i < 70; i++) {
            double a = i * Math.PI * 2 / 70, r = 0.5 + random.nextDouble() * 1.3;
            double x = p.getX() + Math.cos(a) * r, z = p.getZ() + Math.sin(a) * r;
            if (!below.isAir()) {
                p.level().addParticle(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, below),
                        x, p.getY() + 0.1, z, Math.cos(a) * 3, 4 + random.nextDouble() * 3, Math.sin(a) * 3);
            }
            if (i % 2 == 0) {
                p.level().addParticle(ParticleTypes.POOF, x, p.getY() + 0.1, z,
                        Math.cos(a) * 0.14, 0.01, Math.sin(a) * 0.14);
            }
        }
    }

    /** Your own flight. Looking and W flies there; Space and Shift go up and down; Sprint boosts. */
    public static void fly(Minecraft mc, LocalPlayer player) {
        if (!Power.flying(player)) cutOut = 0;
        else if (cutOut > 0) cutOut--;
        if (!Power.flying(player) || cutOut > 0 || player.isPassenger() || player.getAbilities().flying) {
            if (wasFlying) {
                wasFlying = false;
                falling = player.getY();
            }
            land(player);
            return;
        }
        if (!wasFlying) { // take off
            wasFlying = true;
            airTime = 0;
            velocity = new Vec3(0, player.onGround() ? 0.75 : Math.max(0.1, player.getDeltaMovement().y), 0);
        }
        falling = -1.0E9;
        if (player.onGround() && velocity.y < -0.45 && Power.suited(player)) { // dived into the floor
            velocity = Vec3.ZERO;
            player.setDeltaMovement(Vec3.ZERO);
            Network.send(new Network.Use(Ability.FLIGHT.ordinal()));
            slam(player);
            return;
        }
        // skimming the floor only glitches, so cut the thrusters (a fast dive carries on into a hero landing)
        if (++airTime > 15 && velocity.y > -0.45
                && !player.level().noCollision(player, player.getBoundingBox().expandTowards(0, -TOO_LOW, 0))) {
            Network.send(new Network.Use(Ability.FLIGHT.ordinal()));
            cutOut = 20;
            wasFlying = false;
            falling = player.getY();
            player.setDeltaMovement(velocity.x * 0.5, Math.min(0, velocity.y), velocity.z * 0.5);
            return;
        }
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
        if (falling - player.getY() >= 3 && Power.suited(player)) slam(player);
        falling = -1.0E9;
    }

    private static void slam(LocalPlayer player) {
        ClientData.ANIMS.put(player.getId(), new ClientData.Act(Abilities.ANIM_LAND, ClientData.ticks, IronMan.LAND_LENGTH));
        Network.send(new Network.Roll());
        velocity = Vec3.ZERO;
        player.setDeltaMovement(0, player.getDeltaMovement().y, 0);
    }

    /** True while you are still down on one knee, or spinning with the lasers. */
    public static boolean rooted(Player p) {
        ClientData.Act act = ClientData.act(p);
        if (act == null || !Power.isIron(p)) return false;
        int t = ClientData.ticks - act.start();
        return act.type() == Abilities.ANIM_LAND && t < IronMan.LAND_FROZEN
                || act.type() == Abilities.ANIM_LASERS && p.onGround();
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
