package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Draws ropes, barriers, cocoons and stuck webs. */
public final class WorldRender {
    private static final ResourceLocation WEB = new ResourceLocation(CraftwarsMod.ID, "textures/web.png");
    private static final ResourceLocation COCOON = new ResourceLocation(CraftwarsMod.ID, "textures/cocoon.png");

    public static void render(PoseStack pose, Vec3 camera, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        RenderType strands = RenderType.entityTranslucent(WEB);

        VertexConsumer out = buffers.getBuffer(strands);
        Ropes.render(pose, out, partial);
        for (Barrier b : ClientData.barriers) barrier(mc, pose, out, b, partial);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity living && ClientData.web(e) != null && !ClientData.cocooned(e)
                    && !Hands.firstPersonEntity(e)) {
                stuck(pose, out, living, partial);
            }
        }
        buffers.endBatch(strands);

        RenderType wrap = RenderType.entityCutoutNoCull(COCOON);
        VertexConsumer cloth = buffers.getBuffer(wrap);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity living && ClientData.cocooned(e) && !Hands.firstPersonEntity(e)) {
                cocoon(mc, pose, cloth, living, partial);
            }
        }
        buffers.endBatch(wrap);
        out = buffers.getBuffer(strands);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity living && ClientData.cocooned(e) && !Hands.firstPersonEntity(e)) {
                bindings(pose, out, living, partial);
            }
        }
        buffers.endBatch(strands);
        pose.popPose();
    }

    /** Net of fat strands that bulges where something pushes into it. */
    private static void barrier(Minecraft mc, PoseStack pose, VertexConsumer out, Barrier b, float partial) {
        final int cols = 10, rows = 7;
        Vec3 n = b.normal();
        Vec3 along = b.b().subtract(b.a());
        List<LivingEntity> near = mc.level.getEntitiesOfClass(LivingEntity.class, b.bounds());
        Vec3[][] p = new Vec3[cols + 1][rows + 1];
        for (int i = 0; i <= cols; i++) {
            for (int j = 0; j <= rows; j++) {
                double s = i / (double) cols, t = j / (double) rows * 2 - 1;
                double edge = Math.sin(Math.PI * s); // the two ends stay glued
                Vec3 at = b.a().add(along.scale(s)).add(b.side().scale(t * Barrier.HALF * (0.55 + 0.45 * edge)));
                double bulge = Math.sin((ClientData.ticks + partial) * 0.08 + i + j) * 0.02;
                for (LivingEntity e : near) {
                    Vec3 rel = e.getPosition(partial).add(0, e.getBbHeight() / 2, 0).subtract(at);
                    double d = rel.dot(n);
                    double flat = rel.subtract(n.scale(d)).length();
                    double reach = e.getBbWidth() / 2 + 0.1;
                    if (Math.abs(d) < reach && flat < 1.6) {
                        double push = (reach - Math.abs(d)) * (1 - flat / 1.6);
                        bulge += d > 0 ? -push : push;
                    }
                }
                p[i][j] = at.add(n.scale(bulge * edge)).add(0, -0.12 * edge * (1 - t * t), 0);
            }
        }
        for (int i = 0; i <= cols; i++) {
            for (int j = 0; j <= rows; j++) {
                if (i < cols) Quads.strand(pose, out, p[i][j], p[i + 1][j], j == 0 || j == rows ? 0.13 : 0.06);
                if (j < rows) Quads.strand(pose, out, p[i][j], p[i][j + 1], 0.055);
                if (i < cols && j < rows && (i + j) % 2 == 0) Quads.strand(pose, out, p[i][j], p[i + 1][j + 1], 0.035);
            }
        }
        // anchor blobs
        for (Vec3 end : new Vec3[]{b.a(), b.b()}) {
            for (int j = 0; j <= rows; j += 1) Quads.strand(pose, out, end, p[end == b.a() ? 1 : cols - 1][j], 0.08);
        }
    }

    /** A few strands stuck on a creature hit by a web. */
    private static void stuck(PoseStack pose, VertexConsumer out, LivingEntity e, float partial) {
        Vec3 base = e.getPosition(partial);
        double r = e.getBbWidth() * 0.62, h = e.getBbHeight();
        for (int i = 0; i < 7; i++) {
            double a = i * 2.4 + e.getId(), a2 = a + 2.1;
            Vec3 from = base.add(Math.cos(a) * r, h * (0.2 + (i % 4) * 0.2), Math.sin(a) * r);
            Vec3 to = base.add(Math.cos(a2) * r, h * (0.15 + ((i + 2) % 4) * 0.22), Math.sin(a2) * r);
            Quads.strand(pose, out, from, to, 0.07);
        }
        for (int i = 0; i < 3; i++) {
            double a = i * 2.1 + e.getId();
            Quads.strand(pose, out, base.add(Math.cos(a) * r, h * 0.3, Math.sin(a) * r),
                    base.add(Math.cos(a) * r * 2, 0.02, Math.sin(a) * r * 2), 0.06);
        }
    }

    /**
     * Cocoon shape as rings from bottom to top. Each row is {height 0..1, size 0..1}.
     * Tall creatures get a wrapped body with a neck and head, four-legged ones lie
     * lengthwise, and small ones get an egg.
     */
    private static double[][] shape(LivingEntity e) {
        float w = e.getBbWidth(), h = e.getBbHeight();
        if (h / w > 2.0f) {
            return new double[][]{{0, .25}, {.08, .55}, {.35, .75}, {.55, .85}, {.68, 1}, {.74, .55},
                    {.80, .8}, {.90, .85}, {.97, .6}, {1, .1}};
        }
        if (h < 1.0f) {
            return new double[][]{{0, .35}, {.15, .8}, {.4, 1}, {.65, .95}, {.85, .7}, {1, .15}};
        }
        return new double[][]{{0, .45}, {.12, .85}, {.35, 1}, {.6, .95}, {.78, .8}, {.92, .55}, {1, .1}};
    }

    private static boolean lying(LivingEntity e) {
        return e.getBbHeight() / e.getBbWidth() < 1.6f;
    }

    /** A point on the cocoon: t = 0..1 along it, angle round it. */
    private static Vec3 surface(LivingEntity e, float partial, double t, double angle, double size) {
        double w = e.getBbWidth(), h = e.getBbHeight();
        Vec3 base = e.getPosition(partial);
        if (lying(e)) {
            float yaw = Mth.rotLerp(partial, e.yBodyRotO, e.yBodyRot);
            Vec3 f = Vec3.directionFromRotation(0, yaw);
            Vec3 s = new Vec3(-f.z, 0, f.x);
            double length = w * 1.7;
            return base.add(f.scale((t - 0.5) * length))
                    .add(s.scale(Math.cos(angle) * w * 0.62 * size))
                    .add(0, h * 0.5 + Math.sin(angle) * h * 0.55 * size, 0);
        }
        double radius = Math.max(w * 0.72, 0.35) * size;
        return base.add(Math.cos(angle) * radius, t * h * 1.04, Math.sin(angle) * radius);
    }

    private static void cocoon(Minecraft mc, PoseStack pose, VertexConsumer out, LivingEntity e, float partial) {
        double[][] rings = shape(e);
        int sides = 12;
        BlockPos at = BlockPos.containing(e.getEyePosition());
        int light = LevelRenderer.getLightColor(mc.level, at);
        for (int r = 0; r < rings.length - 1; r++) {
            for (int i = 0; i < sides; i++) {
                double a = i * Math.PI * 2 / sides, a2 = (i + 1) * Math.PI * 2 / sides;
                float u = i / (float) sides * 2, u2 = (i + 1) / (float) sides * 2;
                Quads.quad(pose, out,
                        surface(e, partial, rings[r][0], a, rings[r][1]),
                        surface(e, partial, rings[r][0], a2, rings[r][1]),
                        surface(e, partial, rings[r + 1][0], a2, rings[r + 1][1]),
                        surface(e, partial, rings[r + 1][0], a, rings[r + 1][1]),
                        u, (float) rings[r][0] * 2, u2, (float) rings[r + 1][0] * 2, light);
            }
        }
    }

    /** Loose wraps round the cocoon and lines gluing it to the ground. */
    private static void bindings(PoseStack pose, VertexConsumer out, LivingEntity e, float partial) {
        Vec3 last = null;
        for (int i = 0; i <= 60; i++) {
            double t = 0.08 + i / 60.0 * 0.82;
            Vec3 next = surface(e, partial, t, i * 0.75, 1.07 - (lying(e) ? Math.abs(t - 0.5) * 0.5 : 0));
            if (last != null) Quads.strand(pose, out, last, next, 0.05);
            last = next;
        }
        Vec3 base = e.getPosition(partial);
        for (int i = 0; i < 5; i++) {
            double a = i * Math.PI * 0.4 + e.getId();
            Quads.strand(pose, out, surface(e, partial, 0.4, a, 0.9),
                    base.add(Math.cos(a) * (e.getBbWidth() + 0.5), 0.02, Math.sin(a) * (e.getBbWidth() + 0.5)), 0.08);
        }
    }
}
