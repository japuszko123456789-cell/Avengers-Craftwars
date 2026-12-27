package com.avengers.craftwars;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Works out where the hands are, so webs start exactly there. */
public final class Hands {
    public static boolean firstPerson(Player p) {
        Minecraft mc = Minecraft.getInstance();
        return p == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    public static boolean firstPersonEntity(net.minecraft.world.entity.Entity e) {
        Minecraft mc = Minecraft.getInstance();
        return e == mc.getCameraEntity() && mc.options.getCameraType().isFirstPerson();
    }

    /** First-person hand position in camera space: x right, y up, z towards you. */
    public static Vec3 view(Player p, boolean right, float partial) {
        double side = right ? 1 : -1;
        ClientData.Act act = ClientData.act(p);
        if (ClientData.SWINGS.containsKey(p.getUUID())) {
            double bob = Math.sin((ClientData.ticks + partial) * 0.25) * 0.04;
            return right ? new Vec3(0.34, -0.10 + bob, -0.72) : new Vec3(-0.50, -0.38 - bob, -0.70);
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

    public static Vec3 world(Player p, boolean right, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (firstPerson(p)) {
            Camera camera = mc.gameRenderer.getMainCamera();
            Vector3f look = camera.getLookVector(), up = camera.getUpVector(), left = camera.getLeftVector();
            Vec3 v = view(p, right, partial);
            // The hand is drawn with a 70 degree view, the world with yours
            double k = Math.tan(Math.toRadians(mc.options.fov().get()) / 2) / Math.tan(Math.toRadians(35));
            return camera.getPosition()
                    .add(new Vec3(left.x(), left.y(), left.z()).scale(-v.x * k))
                    .add(new Vec3(up.x(), up.y(), up.z()).scale(v.y * k))
                    .add(new Vec3(look.x(), look.y(), look.z()).scale(-v.z));
        }
        float body = Mth.rotLerp(partial, p.yBodyRotO, p.yBodyRot);
        Vec3 forward = Vec3.directionFromRotation(0, body);
        Vec3 sideways = new Vec3(-forward.z, 0, forward.x).scale(right ? 0.36 : -0.36);
        Vec3 shoulder = p.getPosition(partial).add(sideways).add(0, p.isCrouching() ? 1.15 : 1.38, 0);
        Vec3 anchor = ClientData.SWINGS.get(p.getUUID());
        Vec3 aim = anchor != null && right ? anchor.subtract(shoulder).normalize()
                : Vec3.directionFromRotation(p.getViewXRot(partial), p.getViewYRot(partial));
        return shoulder.add(aim.scale(0.65));
    }
}
