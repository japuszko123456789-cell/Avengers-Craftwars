package com.avengers.craftwars;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Works out where the hands are, so webs start exactly there. */
public final class Hands {
    public static boolean firstPersonEntity(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    /** A world direction as seen on your screen: x right, y up, z towards you. */
    public static Vec3 toView(Vec3 d, float partial) {
        double x = -d.dot(Cam.left()), y = d.dot(Cam.up()), z = -d.dot(Cam.look());
        double r = Math.toRadians(Cam.roll);
        return new Vec3(x * Math.cos(r) - y * Math.sin(r), x * Math.sin(r) + y * Math.cos(r), z);
    }

    /** First-person hand position on screen. */
    public static Vec3 view(Player p, boolean right, float partial) {
        double side = right ? 1 : -1;
        ClientData.Act act = ClientData.act(p);
        Vec3 point = ClientData.SWINGS.get(p.getUUID());
        if (point == null && ClientEvents.climbArms(p)) { // hand over hand
            double step = Math.sin(ClientEvents.climbCycle(p, partial) + (right ? 0 : Math.PI));
            return new Vec3(side * (0.44 - step * 0.04), -0.16 + step * 0.22, -0.78 - Math.max(0, step) * 0.08);
        }
        if (Power.isIron(p)) {
            boolean shooting = act != null && act.type() == (right ? Abilities.ANIM_BLAST_R : Abilities.ANIM_BLAST_L);
            if (shooting) {
                float t = ClientData.ticks - act.start() + partial;
                double back = t < IronMan.BLAST_FIRE ? 0 : Math.max(0, 1 - (t - IronMan.BLAST_FIRE) / 5.0) * 0.08;
                Vec3 rest = new Vec3(side * 0.62, -0.78, -0.75);
                return rest.lerp(new Vec3(side * 0.30, -0.20, -0.74 + back), SuitLayer.blastRaise(t));
            }
            return new Vec3(side * 0.56, -0.4, -0.85);
        }
        if (Power.isHulk(p) && act != null) {
            float t = ClientData.ticks - act.start() + partial;
            if (act.type() == Hulk.ANIM_SMASH) {
                return new Vec3(side * 0.34, Mth.lerp(Mth.clamp((t - 6) / 3f, 0, 1), 0.3, -0.55), -0.75);
            }
            if (act.type() == Hulk.ANIM_CLAP) {
                return new Vec3(side * Mth.lerp(Mth.clamp((t - 5) / 2f, 0, 1), 0.8, 0.08), -0.25, -0.75);
            }
            if (act.type() == Hulk.ANIM_HOLD) return new Vec3(side * 0.62, 0.18, -0.9);
            return new Vec3(side * 0.45, -0.4, -0.75);
        }
        if (Power.isStrange(p) && act != null) {
            double t = ClientData.ticks - act.start() + partial;
            if (act.type() == Strange.ANIM_PORTAL && right) {
                return new Vec3(0.28 + Math.cos(t * 0.7) * 0.14, -0.24 + Math.sin(t * 0.7) * 0.14, -0.75);
            }
            // held low and wide for the shield so you can still see
            if (act.type() == Strange.ANIM_TIME) return new Vec3(side * 0.24, -0.36, -0.72);
            return act.type() == Strange.ANIM_SHIELD ? new Vec3(side * 0.55, -0.42, -0.8) : new Vec3(side * 0.34, -0.3, -0.75);
        }
        if (point == null && act == null && right == mainRight(p) && ClientData.holdsLead(p)) {
            return new Vec3(side * 0.36, -0.32, -0.75);
        }
        if (point != null) {
            double bob = Math.sin((ClientData.ticks + partial) * 0.22) * 0.02;
            if (!right) return new Vec3(-0.46, -0.34 - bob, -0.72);
            Vec3 d = toView(point.subtract(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()).normalize(), partial);
            return new Vec3(0.30 + Mth.clamp(d.x, -1, 1) * 0.12, -0.20 + Mth.clamp(d.y, -0.4, 1) * 0.14 + bob, -0.72);
        }
        double kick = 0;
        if (act != null) {
            double t = ClientData.ticks - act.start() + partial;
            int gap = act.type() == Abilities.ANIM_COCOON ? 4 : 8;
            double phase = ((t + (right ? 0 : gap / 2.0)) % gap) / gap;
            kick = Math.max(0, 1 - phase * 2.5) * 0.14;
        }
        return new Vec3(side * 0.32, -0.26 + kick * 0.4, -0.75 + kick);
    }

    public static boolean mainRight(Player p) {
        return p.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
    }

    public static Vec3 world(Player p, boolean right, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (firstPersonEntity(p)) {
            Vec3 v = view(p, right, partial);
            double r = Math.toRadians(Cam.roll);
            double x = v.x * Math.cos(r) + v.y * Math.sin(r), y = -v.x * Math.sin(r) + v.y * Math.cos(r);
            // The hand is drawn with a 70 degree view, the world with a wider one
            double k = Math.tan(Math.toRadians(Motion.worldFov) / 2) / Math.tan(Math.toRadians(35));
            return Cam.position()
                    .add(Cam.left().scale(-x * k))
                    .add(Cam.up().scale(y * k))
                    .add(Cam.look().scale(-v.z));
        }
        float body = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
        Vec3 forward = Vec3.directionFromRotation(0, body);
        Vec3 side = new Vec3(-forward.z, 0, forward.x).scale(right ? 0.34 : -0.34);
        Vec3 shoulder = side.add(0, p.isCrouching() ? 0.3 : 0.48, 0); // from the body's middle
        Vec3 middle = p.getPosition(partial).add(0, 0.9, 0);
        if (ClientData.SWINGS.containsKey(p.getUUID())) { // arm straight up the leaning body
            Vector3f local = shoulder.add(0, 0.6, 0).toVector3f();
            Motion.tilt(p, partial).transform(local);
            return middle.add(local.x, local.y, local.z);
        }
        if (Power.isIron(p)) {
            if (IronClient.airborne(p)) {
                ClientData.Act act = ClientData.act(p);
                boolean shooting = act != null && act.type() == (right ? Abilities.ANIM_BLAST_R : Abilities.ANIM_BLAST_L);
                if (!shooting) {
                    Vector3f local = side.add(0, -0.15, 0).toVector3f();
                    IronClient.tilt(p, partial).transform(local);
                    return middle.add(local.x, local.y, local.z);
                }
            }
        } else if (ClientData.holdsLead(p) && right == mainRight(p) && ClientData.act(p) == null) {
            return middle.add(shoulder).add(forward.scale(0.55)).add(0, -0.43, 0);
        }
        Vec3 point = ClientData.TETHERS.get(p.getUUID());
        Vec3 aim = point != null && right ? point.subtract(middle.add(shoulder)).normalize()
                : Vec3.directionFromRotation(p.getViewXRot(partial), p.getViewYRot(partial));
        return middle.add(shoulder).add(aim.scale(0.62));
    }
}
