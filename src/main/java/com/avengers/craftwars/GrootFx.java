package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Groot's vines, ball of branches, roots and fireflies: solid little beams of bark and points of light. */
@Mod.EventBusSubscriber(modid = CraftwarsMod.ID, value = Dist.CLIENT)
public final class GrootFx {
    private static final ResourceLocation BARK = new ResourceLocation(CraftwarsMod.ID, "textures/magic/bark.png");
    private static final ResourceLocation LEAF = new ResourceLocation(CraftwarsMod.ID, "textures/magic/leaf.png");
    private static final ResourceLocation WHITE = new ResourceLocation(CraftwarsMod.ID, "textures/white.png");

    private record Fx(int caster, int kind, Vec3 at, int start, int ticks, float size) {}

    private static final List<Fx> LIVE = new ArrayList<>();
    private static MultiBufferSource.BufferSource own;

    static void add(Network.Vine m) {
        LIVE.add(new Fx(m.caster(), m.kind(), m.at(), ClientData.ticks, m.ticks(), m.size()));
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            LIVE.clear();
            return;
        }
        LIVE.removeIf(f -> ClientData.ticks - f.start >= f.ticks || ClientData.ticks < f.start);
        if (LIVE.isEmpty()) return;
        if (own == null) own = MultiBufferSource.immediate(new BufferBuilder(1 << 18));
        float partial = event.getPartialTick();
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (Fx f : LIVE) {
            float t = ClientData.ticks - f.start + partial;
            switch (f.kind) {
                case Groot.FX_VINE -> lash(mc, pose, f, t, partial);
                case Groot.FX_BARK -> ball(mc, pose, f, t);
                case Groot.FX_ROOT -> roots(mc, pose, f, t);
                default -> flies(pose, f, t);
            }
        }
        own.endBatch();
        pose.popPose();
    }

    /** Out fast, a moment held, and back: two strands twisted round each other. */
    private static void lash(Minecraft mc, PoseStack pose, Fx f, float t, float partial) {
        Entity e = mc.level.getEntity(f.caster);
        if (e == null) return;
        boolean first = e == mc.player && mc.options.getCameraType().isFirstPerson();
        Vec3 look = e.getViewVector(partial), side = look.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 from = first ? e.getEyePosition(partial).add(side.scale(0.35)).add(look.scale(0.4)).add(0, -0.3, 0)
                : e.getPosition(partial).add(0, 1.5, 0).add(side.scale(0.5)).add(look.scale(0.4));
        float reach = Math.min(Mth.clamp(t / 4, 0, 1), Mth.clamp((f.ticks - t) / 4, 0, 1));
        Vec3 span = f.at.subtract(from).scale(reach);
        Vec3 across = span.cross(new Vec3(0, 1, 0)).normalize(), up = across.cross(span).normalize();
        VertexConsumer out = own.getBuffer(RenderType.entityCutoutNoCull(BARK));
        int pieces = 16;
        for (int strand = 0; strand < 2; strand++) {
            Vec3 last = from;
            for (int i = 1; i <= pieces; i++) {
                float k = i / (float) pieces;
                double turn = k * 14 + strand * Math.PI - t * 0.5, wide = 0.13 * Math.sin(Math.PI * k);
                Vec3 next = from.add(span.scale(k)).add(across.scale(Math.cos(turn) * wide))
                        .add(up.scale(Math.sin(turn) * wide));
                beam(mc, out, pose, last, next, 0.11f - k * 0.06f);
                last = next;
            }
        }
    }

    /** Branches climbing from the ground and weaving shut overhead, with leaves where they cross. */
    private static void ball(Minecraft mc, PoseStack pose, Fx f, float t) {
        float grow = Mth.clamp(t / 12, 0, 1);
        double r = Groot.DOME;
        Vec3 middle = f.at.add(0, 1, 0);
        VertexConsumer out = own.getBuffer(RenderType.entityCutoutNoCull(BARK));
        List<Vec3> leaves = new ArrayList<>();
        int branches = 14;
        for (int b = 0; b < branches; b++) {
            for (int way = -1; way <= 1; way += 2) {
                Vec3 last = null;
                for (int i = 0; i <= 12; i++) {
                    float k = i / 12f * grow;
                    double rise = -0.32 + k * (Math.PI / 2 + 0.32);
                    double round = b * Mth.TWO_PI / branches + way * k * 1.7;
                    Vec3 next = middle.add(Math.cos(round) * Math.cos(rise) * r, Math.sin(rise) * r,
                            Math.sin(round) * Math.cos(rise) * r);
                    if (last != null) beam(mc, out, pose, last, next, 0.14f - k * 0.08f);
                    if (way == 1 && i % 3 == 2) leaves.add(next);
                    last = next;
                }
            }
        }
        out = own.getBuffer(RenderType.entityCutoutNoCull(LEAF));
        for (Vec3 at : leaves) leaf(mc, out, pose, at, 0.28f * grow);
    }

    private static void roots(Minecraft mc, PoseStack pose, Fx f, float t) {
        float grow = Math.min(Mth.clamp(t / 6, 0, 1), Mth.clamp((f.ticks - t) / 6, 0, 1));
        double r = f.size / 2 + 0.25;
        VertexConsumer out = own.getBuffer(RenderType.entityCutoutNoCull(BARK));
        for (int b = 0; b < 5; b++) {
            Vec3 last = null;
            for (int i = 0; i <= 8; i++) {
                float k = i / 8f;
                double round = b * Mth.TWO_PI / 5 + k * 3.4, wide = r + (1 - k) * 0.35 * (1 - k);
                Vec3 next = f.at.add(Math.cos(round) * wide, k * 1.1 * grow - 0.05, Math.sin(round) * wide);
                if (last != null) beam(mc, out, pose, last, next, 0.12f - k * 0.08f);
                last = next;
            }
        }
    }

    private static void flies(PoseStack pose, Fx f, float t) {
        Random random = new Random(f.start * 31L + f.caster);
        float fade = Math.min(Mth.clamp(t / 20, 0, 1), Mth.clamp((f.ticks - t) / 40, 0, 1));
        VertexConsumer out = own.getBuffer(RenderType.eyes(WHITE));
        for (int i = 0; i < 90; i++) {
            double round = random.nextDouble() * Mth.TWO_PI, far = 0.6 + random.nextDouble() * 7;
            double high = 0.3 + random.nextDouble() * 3.5, odd = random.nextDouble() * 10;
            double spread = Mth.clamp(t / 40, 0.1f, 1); // they drift out from him
            Vec3 at = f.at.add(Math.cos(round + t * 0.008) * far * spread + Math.sin(t * 0.07 + odd) * 0.3,
                    high * spread + Math.sin(t * 0.05 + odd * 2) * 0.3,
                    Math.sin(round + t * 0.008) * far * spread + Math.cos(t * 0.06 + odd) * 0.3);
            float glow = fade * (0.75f + 0.25f * Mth.sin((float) (t * 0.2 + odd * 3)));
            cube(out, pose, at, 0.028f, (int) (255 * glow), (int) (235 * glow), (int) (90 * glow));
            cube(out, pose, at, 0.07f, (int) (60 * glow), (int) (55 * glow), (int) (12 * glow));
        }
    }

    private static int light(Minecraft mc, Vec3 at) {
        return LevelRenderer.getLightColor(mc.level, BlockPos.containing(at));
    }

    /** A square rod from a to b. */
    private static void beam(Minecraft mc, VertexConsumer out, PoseStack pose, Vec3 a, Vec3 b, float thick) {
        Vec3 along = b.subtract(a);
        if (along.lengthSqr() < 1e-6) return;
        Vec3 d = along.normalize();
        Vec3 x = d.cross(Math.abs(d.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize().scale(thick / 2);
        Vec3 y = d.cross(x);
        Vec3[] ring = {x.add(y), y.subtract(x), x.add(y).scale(-1), x.subtract(y)};
        int light = light(mc, a);
        float long_ = (float) Math.min(1, along.length() * 2);
        for (int i = 0; i < 4; i++) {
            Vec3 p = ring[i], q = ring[(i + 1) % 4];
            Vec3 n = p.add(q).normalize();
            vertex(out, pose, a.add(p), 0, 0, n, light);
            vertex(out, pose, a.add(q), 1, 0, n, light);
            vertex(out, pose, b.add(q), 1, long_, n, light);
            vertex(out, pose, b.add(p), 0, long_, n, light);
        }
    }

    private static void leaf(Minecraft mc, VertexConsumer out, PoseStack pose, Vec3 at, float size) {
        int light = light(mc, at);
        for (int i = 0; i < 2; i++) {
            Vec3 x = i == 0 ? new Vec3(size, 0, size) : new Vec3(size, 0, -size), y = new Vec3(0, size, 0);
            Vec3 n = new Vec3(0, 1, 0);
            vertex(out, pose, at.subtract(x).subtract(y), 0, 1, n, light);
            vertex(out, pose, at.add(x).subtract(y), 1, 1, n, light);
            vertex(out, pose, at.add(x).add(y), 1, 0, n, light);
            vertex(out, pose, at.subtract(x).add(y), 0, 0, n, light);
        }
    }

    private static void cube(VertexConsumer out, PoseStack pose, Vec3 c, float half, int r, int g, int b) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float[][] faces = {
                {-1, -1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1}, {1, -1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1},
                {-1, -1, -1, 1, -1, -1, 1, -1, 1, -1, -1, 1}, {-1, 1, -1, -1, 1, 1, 1, 1, 1, 1, 1, -1},
                {-1, -1, -1, -1, 1, -1, 1, 1, -1, 1, -1, -1}, {-1, -1, 1, 1, -1, 1, 1, 1, 1, -1, 1, 1}};
        for (float[] f : faces) {
            for (int i = 0; i < 12; i += 3) {
                out.vertex(m, (float) c.x + f[i] * half, (float) c.y + f[i + 1] * half, (float) c.z + f[i + 2] * half)
                        .color(r, g, b, 255).uv(0.5f, 0.5f).overlayCoords(OverlayTexture.NO_OVERLAY)
                        .uv2(0xF000F0).normal(n, 0, 1, 0).endVertex();
            }
        }
    }

    private static void vertex(VertexConsumer out, PoseStack pose, Vec3 at, float u, float v, Vec3 normal, int light) {
        out.vertex(pose.last().pose(), (float) at.x, (float) at.y, (float) at.z).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.last().normal(), (float) normal.x, (float) normal.y, (float) normal.z).endVertex();
    }
}
