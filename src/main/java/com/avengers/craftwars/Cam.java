package com.avengers.craftwars;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** The camera angles that were really used this frame, including the spider movement. */
public final class Cam {
    /** Full camera spins during flips and rolls. Can be switched off in the menu. */
    public static boolean spin = true;
    public static float yaw, pitch, roll;

    public static Vec3 look() {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    public static Vec3 up() {
        return Vec3.directionFromRotation(pitch - 90, yaw);
    }

    public static Vec3 left() {
        return up().cross(look());
    }

    public static Vec3 position() {
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        return camera.getPosition();
    }
}
