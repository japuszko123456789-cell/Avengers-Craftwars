package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Draws ropes, barriers, web wraps and the attach-point marker. */
public final class WorldRender {
    private static final ResourceLocation MARKER = new ResourceLocation(CraftwarsMod.ID, "textures/marker.png");

    public static void render(PoseStack pose, Vec3 camera, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        Ropes.render(pose, buffers, partial);
        for (Barrier b : ClientData.barriers) barrier(mc, pose, buffers, b, partial);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity living && ClientData.cocooned(e) && !Hands.firstPersonEntity(e)) {
                wraps(mc, pose, buffers, living, partial);
            }
        }
        Vec3 anchor = ClientData.SWINGS.get(mc.player.getUUID());
        if (anchor != null) {
            float age = ClientData.ticks - ClientData.attachedAt + partial;
            marker(pose, buffers, anchor, camera, 0.45 + Math.max(0, 1 - age / 6) * 0.9, age * 0.06);
            if (age < 10) marker(pose, buffers, anchor, camera, 0.4 + age * 0.22, -age * 0.1); // burst ring
        } else if (ClientData.preview != null) {
            marker(pose, buffers, ClientData.preview, camera, 0.22, 0);
        }
        buffers.endBatch();
        pose.popPose();
    }

    /** Spinning target that always faces you and keeps its size on screen when far. */
    private static void marker(PoseStack pose, MultiBufferSource buffers, Vec3 at, Vec3 camera, double size, double spin) {
        Vec3 to = camera.subtract(at);
        double distance = to.length();
        Vec3 n = to.normalize();
        Vec3 ref = Math.abs(n.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 x = ref.cross(n).normalize(), y = n.cross(x);
        double s = size * Math.max(1, distance / 9) / 2;
        Vec3 r = x.scale(Math.cos(spin)).add(y.scale(Math.sin(spin))).scale(s);
        Vec3 u = y.scale(Math.cos(spin)).subtract(x.scale(Math.sin(spin))).scale(s);
        Vec3 c = at.add(n.scale(0.3));
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(MARKER));
        Quads.quad(pose, out, c.subtract(r).add(u), c.add(r).add(u), c.add(r).subtract(u), c.subtract(r).subtract(u),
                0, 0, 1, 1, Quads.FULL, 255);
    }

    /** A thick cobweb wall that bulges where something pushes into it. */
    private static void barrier(Minecraft mc, PoseStack pose, MultiBufferSource buffers, Barrier b, float partial) {
        final int cols = 10, rows = 6;
        Vec3 n = b.normal();
        Vec3 along = b.b().subtract(b.a());
        List<LivingEntity> near = mc.level.getEntitiesOfClass(LivingEntity.class, b.bounds());
        Vec3[][] p = new Vec3[cols + 1][rows + 1];
        for (int i = 0; i <= cols; i++) {
            for (int j = 0; j <= rows; j++) {
                double s = i / (double) cols, t = j / (double) rows * 2 - 1;
                double edge = Math.sin(Math.PI * s);
                Vec3 at = b.a().add(along.scale(s)).add(b.side().scale(t * Barrier.HALF * (0.6 + 0.4 * edge)));
                double bulge = Math.sin((ClientData.ticks + partial) * 0.07 + i * 0.7 + j) * 0.025;
                for (LivingEntity e : near) {
                    Vec3 rel = e.getPosition(partial).add(0, e.getBbHeight() / 2, 0).subtract(at);
                    double d = rel.dot(n);
                    double flat = rel.subtract(n.scale(d)).length();
                    double reach = e.getBbWidth() / 2 + 0.15;
                    if (Math.abs(d) < reach && flat < 1.6) {
                        double push = (reach - Math.abs(d)) * (1 - flat / 1.6);
                        bulge += d > 0 ? -push : push;
                    }
                }
                p[i][j] = at.add(n.scale(bulge * edge));
            }
        }
        int left = ClientData.barrierTicksLeft(b.id());
        int stage = left > 240 ? 0 : Math.min(4, 1 + (240 - left) / 60);
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(b.a().lerp(b.b(), 0.5)));
        double tiles = Math.max(1, Math.round(along.length() / 1.5));

        VertexConsumer net = Quads.net(buffers, stage);
        for (double layer : new double[]{-0.09, 0.09}) { // two sheets give it depth
            Vec3 off = n.scale(layer);
            float shift = layer > 0 ? 0.5f : 0;
            for (int i = 0; i < cols; i++) {
                for (int j = 0; j < rows; j++) {
                    Quads.quad(pose, net, p[i][j].add(off), p[i + 1][j].add(off), p[i + 1][j + 1].add(off), p[i][j + 1].add(off),
                            (float) (i * tiles / cols) + shift, (float) (j * 2.0 / rows) + shift,
                            (float) ((i + 1) * tiles / cols) + shift, (float) ((j + 1) * 2.0 / rows) + shift,
                            light, 255);
                }
            }
        }
        VertexConsumer rope = Quads.rope(buffers, stage);
        double thick = 0.17 - stage * 0.02;
        for (int i = 0; i < cols; i++) {
            Quads.beam(pose, rope, p[i][0], p[i + 1][0], thick, light);
            Quads.beam(pose, rope, p[i][rows], p[i + 1][rows], thick, light);
            Quads.beam(pose, rope, p[i][rows / 2], p[i + 1][rows / 2], thick * 0.6, light);
        }
        for (Vec3 end : new Vec3[]{b.a(), b.b()}) {
            int i = end == b.a() ? 0 : cols;
            for (int j = 0; j <= rows; j += rows / 2) Quads.beam(pose, rope, end, p[i][j], thick, light);
            for (int j = 0; j < rows; j++) Quads.beam(pose, rope, p[i][j], p[i][j + 1], thick * 0.8, light);
        }
        for (Vec3 end : new Vec3[]{b.a(), b.b()}) {
            Vec3 face = Ropes.surface(mc.level, end);
            if (face != null) Quads.splat(pose, buffers, end, face, 1.0, stage, light);
        }
    }

    /** A few thick loops round a cocooned creature; they snap off one by one. */
    private static void wraps(Minecraft mc, PoseStack pose, MultiBufferSource buffers, LivingEntity e, float partial) {
        int stage = CocoonLayer.stage(ClientData.web(e));
        VertexConsumer out = Quads.rope(buffers, stage);
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(e.getEyePosition()));
        Vec3 base = e.getPosition(partial);
        double r = e.getBbWidth() * 0.62, h = e.getBbHeight();
        for (int loop = 0; loop < 4 - stage; loop++) {
            double y = h * (0.2 + loop * 0.17);
            Vec3 last = null;
            for (int i = 0; i <= 8; i++) {
                double a = i * Math.PI / 4 + e.getId();
                Vec3 next = base.add(Math.cos(a) * r, y + Math.sin(a + loop) * h * 0.06, Math.sin(a) * r);
                if (last != null) Quads.beam(pose, out, last, next, 0.11, light);
                last = next;
            }
        }
        for (int i = 0; i < 4 - stage; i++) { // feet of the glue lines
            double a = i * Math.PI / 2 + e.getId();
            Quads.splat(pose, buffers, base.add(Math.cos(a) * (r + 0.5), 0, Math.sin(a) * (r + 0.5)),
                    new Vec3(0, 1, 0), 0.55, stage, light);
        }
        out = Quads.rope(buffers, stage);
        for (int i = 0; i < 4 - stage; i++) { // glued to the ground
            double a = i * Math.PI / 2 + e.getId();
            Vec3 foot = base.add(Math.cos(a) * (r + 0.5), 0.04, Math.sin(a) * (r + 0.5));
            Quads.beam(pose, out, base.add(Math.cos(a) * r, h * 0.35, Math.sin(a) * r), foot, 0.1, light);
        }
    }
}
