package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;

/** Small helpers to draw fat web ribbons in the world. */
public final class Quads {
    public static void quad(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                            float u0, float v0, float u1, float v1, int light) {
        Vec3 n = b.subtract(a).cross(d.subtract(a)).normalize();
        point(pose, out, a, u0, v0, n, light);
        point(pose, out, b, u1, v0, n, light);
        point(pose, out, c, u1, v1, n, light);
        point(pose, out, d, u0, v1, n, light);
    }

    private static void point(PoseStack pose, VertexConsumer out, Vec3 p, float u, float v, Vec3 n, int light) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color(255, 255, 255, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(pose.last().normal(), (float) n.x, Math.abs((float) n.y) + 0.5f, (float) n.z)
                .endVertex();
    }

    /** A thick strand made of two crossed ribbons, so it looks fat from every side. */
    public static void strand(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, double width) {
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1.0E-6) return;
        Vec3 ref = Math.abs(dir.normalize().y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 s = dir.cross(ref).normalize().scale(width / 2);
        Vec3 t = dir.cross(s).normalize().scale(width / 2);
        float len = (float) dir.length();
        int light = LightTexture.pack(12, 15);
        quad(pose, out, a.subtract(s), a.add(s), b.add(s), b.subtract(s), 0, 0, 1, len, light);
        quad(pose, out, a.subtract(t), a.add(t), b.add(t), b.subtract(t), 0, 0, 1, len, light);
    }
}
