package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Blocky 3D web pieces. Textures come in five dissolve stages: 0 fresh, 4 nearly gone. */
public final class Quads {
    public static final int FULL = 0x00F000F0;
    private static final RenderType[] ROPE = stages("web"), NET = stages("net"), SPLAT = stages("splat");

    private static RenderType[] stages(String name) {
        RenderType[] out = new RenderType[5];
        for (int i = 0; i < 5; i++) {
            out[i] = RenderType.entityCutoutNoCull(
                    new ResourceLocation(CraftwarsMod.ID, "textures/" + name + "_" + i + ".png"));
        }
        return out;
    }

    /** The light of the world at this spot. */
    public static int light(Vec3 at) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level == null ? FULL : net.minecraft.client.renderer.LevelRenderer.getLightColor(level,
                net.minecraft.core.BlockPos.containing(at));
    }

    public static VertexConsumer rope(MultiBufferSource buffers, int stage) {
        return buffers.getBuffer(ROPE[Mth.clamp(stage, 0, 4)]);
    }

    public static VertexConsumer net(MultiBufferSource buffers, int stage) {
        return buffers.getBuffer(NET[Mth.clamp(stage, 0, 4)]);
    }

    /** A flat spider web stuck onto a surface that faces along normal. */
    public static void splat(PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 normal, double size,
                             int stage) {
        int light = light(at.add(normal.scale(0.2)));
        Vec3 ref = Math.abs(normal.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 x = ref.cross(normal).normalize().scale(size / 2);
        Vec3 y = normal.cross(x).normalize().scale(size / 2);
        Vec3 c = at.add(normal.scale(0.015));
        VertexConsumer out = buffers.getBuffer(SPLAT[Mth.clamp(stage, 0, 4)]);
        quad(pose, out, c.subtract(x).add(y), c.add(x).add(y), c.add(x).subtract(y), c.subtract(x).subtract(y),
                0, 0, 1, 1, light, 255);
    }

    /** One seamless square tube through all the points, so there are no bumps at the joints. */
    public static void tube(PoseStack pose, VertexConsumer out, Vec3[] points, double[] widths) {
        int n = points.length;
        Vec3[][] rings = new Vec3[n][];
        Vec3 side = null;
        for (int i = 0; i < n; i++) {
            Vec3 tangent = points[Math.min(n - 1, i + 1)].subtract(points[Math.max(0, i - 1)]).normalize();
            if (side != null) side = side.subtract(tangent.scale(side.dot(tangent))); // carry it along: no twisting
            if (side == null || side.lengthSqr() < 1.0E-4) {
                Vec3 ref = Math.abs(tangent.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
                side = tangent.cross(ref);
            }
            side = side.normalize();
            Vec3 s = side.scale(widths[i] / 2);
            Vec3 t = tangent.cross(side).normalize().scale(widths[i] / 2);
            Vec3 p = points[i];
            rings[i] = new Vec3[]{p.add(s).add(t), p.subtract(s).add(t), p.subtract(s).subtract(t), p.add(s).subtract(t)};
        }
        int[] shades = {255, 215, 180, 230};
        float v = 0;
        for (int i = 0; i < n - 1; i++) {
            float next = v + (float) points[i].distanceTo(points[i + 1]);
            int light = light(points[i].lerp(points[i + 1], 0.5));
            for (int k = 0; k < 4; k++) {
                int l = (k + 1) % 4;
                quad(pose, out, rings[i][k], rings[i][l], rings[i + 1][l], rings[i + 1][k], 0, v, 0.25f, next, light, shades[k]);
            }
            v = next;
        }
    }

    public static void quad(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                            float u0, float v0, float u1, float v1, int light, int shade) {
        Vec3 n = b.subtract(a).cross(d.subtract(a)).normalize();
        point(pose, out, a, u0, v0, n, light, shade);
        point(pose, out, b, u1, v0, n, light, shade);
        point(pose, out, c, u1, v1, n, light, shade);
        point(pose, out, d, u0, v1, n, light, shade);
    }

    private static void point(PoseStack pose, VertexConsumer out, Vec3 p, float u, float v, Vec3 n,
                              int light, int shade) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color(shade, shade, shade, 255)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(pose.last().normal(), (float) n.x * 0.3f, 1f, (float) n.z * 0.3f)
                .endVertex();
    }

    /** A square bar from a to b, like a stretched block, with end caps. */
    public static void beam(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, double width, int light) {
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1.0E-6 || width <= 0) return;
        Vec3 unit = dir.normalize();
        Vec3 ref = Math.abs(unit.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 s = unit.cross(ref).normalize().scale(width / 2);
        Vec3 t = unit.cross(s).normalize().scale(width / 2);
        Vec3[] ca = {a.add(s).add(t), a.subtract(s).add(t), a.subtract(s).subtract(t), a.add(s).subtract(t)};
        Vec3[] cb = {b.add(s).add(t), b.subtract(s).add(t), b.subtract(s).subtract(t), b.add(s).subtract(t)};
        int[] shades = {255, 215, 180, 230};
        float u = (float) Math.max(width, 0.25), len = (float) dir.length();
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quad(pose, out, ca[i], ca[j], cb[j], cb[i], 0, 0, u, len, light, shades[i]);
        }
        quad(pose, out, ca[0], ca[1], ca[2], ca[3], 0, 0, u, u, light, 200);
        quad(pose, out, cb[0], cb[1], cb[2], cb[3], 0, 0, u, u, light, 200);
    }

    private static final RenderType GLOW = RenderType.entityTranslucentEmissive(
            new ResourceLocation(CraftwarsMod.ID, "textures/white.png"));

    public static VertexConsumer glow(MultiBufferSource buffers) {
        return buffers.getBuffer(GLOW);
    }

    private static void glowPoint(PoseStack pose, VertexConsumer out, Vec3 p, int rgb, float alpha) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, (int) (alpha * 255))
                .uv(0.5f, 0.5f).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL)
                .normal(pose.last().normal(), 0, 1, 0).endVertex();
    }

    /** A glowing square bar that can taper and fade: the flames and lasers are made of these. */
    public static void glowBar(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, double widthA, double widthB,
                               int rgb, float alphaA, float alphaB) {
        Vec3 dir = b.subtract(a);
        if (dir.lengthSqr() < 1.0E-8) return;
        Vec3 unit = dir.normalize();
        Vec3 ref = Math.abs(unit.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 s = unit.cross(ref).normalize();
        Vec3 t = unit.cross(s).normalize();
        Vec3[] ring = {s.add(t), t.subtract(s), s.add(t).scale(-1), s.subtract(t)};
        for (int i = 0; i < 4; i++) {
            Vec3 p = ring[i].scale(0.5), q = ring[(i + 1) % 4].scale(0.5);
            glowPoint(pose, out, a.add(p.scale(widthA)), rgb, alphaA);
            glowPoint(pose, out, a.add(q.scale(widthA)), rgb, alphaA);
            glowPoint(pose, out, b.add(q.scale(widthB)), rgb, alphaB);
            glowPoint(pose, out, b.add(p.scale(widthB)), rgb, alphaB);
        }
    }

    private static final RenderType[] FIRE = new RenderType[8];
    private static final RenderType HALO = RenderType.entityTranslucentEmissive(
            new ResourceLocation(CraftwarsMod.ID, "textures/halo.png"));

    private static RenderType fireFrame(int i) {
        if (FIRE[i] == null) {
            FIRE[i] = RenderType.entityTranslucentEmissive(
                    new ResourceLocation(CraftwarsMod.ID, "textures/fire_" + i + ".png"));
        }
        return FIRE[i];
    }

    /** Animated pixel fire from a nozzle towards dir: two layers of crossed sheets and a soft glow. */
    public static void fire(PoseStack pose, MultiBufferSource buffers, Vec3 from, Vec3 dir, double length,
                            double width, float time) {
        Vec3 unit = dir.normalize();
        Vec3 ref = Math.abs(unit.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 s = unit.cross(ref).normalize();
        Vec3 t = unit.cross(s).normalize();
        int frame = (int) Math.floor(time * 0.9f);
        for (int layer = 0; layer < 2; layer++) {
            VertexConsumer out = buffers.getBuffer(fireFrame(Math.floorMod(frame + layer * 3, 8)));
            double flicker = 1 + Math.sin(time * (2.3 + layer) + layer * 2) * 0.1;
            double len = length * flicker * (layer == 0 ? 1 : 0.6), half = width * (layer == 0 ? 1 : 0.6);
            for (int k = 0; k < 2; k++) {
                Vec3 side = (layer == 0 ? (k == 0 ? s : t) : (k == 0 ? s.add(t) : s.subtract(t)).normalize()).scale(half);
                Vec3 end = from.add(unit.scale(len));
                sheet(pose, out, from.subtract(side), from.add(side), end.add(side), end.subtract(side));
            }
        }
        halo(pose, buffers, from.add(unit.scale(0.04)), width * 1.7);
    }

    /** A soft ball of light. */
    public static void halo(PoseStack pose, MultiBufferSource buffers, Vec3 at, double size) {
        VertexConsumer out = buffers.getBuffer(HALO);
        double h = size / 2;
        Vec3 x = new Vec3(h, 0, 0), y = new Vec3(0, h, 0), z = new Vec3(0, 0, h);
        for (Vec3[] plane : new Vec3[][]{{x, y}, {z, y}, {x, z}}) {
            Vec3 a = plane[0], b = plane[1];
            sheet(pose, out, at.subtract(a).add(b), at.add(a).add(b), at.add(a).subtract(b), at.subtract(a).subtract(b));
        }
    }

    private static void sheet(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, Vec3 c, Vec3 d) {
        Vec3[] p = {a, b, c, d};
        float[][] uv = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        for (int i = 0; i < 4; i++) {
            out.vertex(pose.last().pose(), (float) p[i].x, (float) p[i].y, (float) p[i].z).color(255, 255, 255, 255)
                    .uv(uv[i][0], uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(FULL)
                    .normal(pose.last().normal(), 0, 1, 0).endVertex();
        }
    }

    /** A little cube, used for knots and blobs. */
    public static void cube(PoseStack pose, VertexConsumer out, Vec3 at, double size, int light) {
        beam(pose, out, at.add(0, -size / 2, 0), at.add(0, size / 2, 0), size, light);
    }
}
