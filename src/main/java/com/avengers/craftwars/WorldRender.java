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
        lasers(mc, pose, buffers, partial);
        for (Barrier b : ClientData.barriers) barrier(mc, pose, buffers, b, partial);
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof LivingEntity living && ClientData.cocooned(e) && !ClientData.CARRIED.contains(e.getId())
                    && !Hands.firstPersonEntity(e)) {
                wraps(mc, pose, buffers, living, partial);
            }
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            ClientData.Wrapping wrapping = ClientData.wrapping(e);
            if (wrapping != null && !Hands.firstPersonEntity(e)) fillCircle(mc, pose, buffers, e, wrapping.hits(), partial);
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

    /** Repulsor shots and the chest laser. */
    private static void lasers(Minecraft mc, PoseStack pose, MultiBufferSource buffers, float partial) {
        for (ClientData.Zap zap : ClientData.ZAPS) {
            if (!(mc.level.getEntity(zap.shooter) instanceof net.minecraft.world.entity.player.Player p)) continue;
            if (zap.from == null) zap.from = Hands.world(p, zap.right, partial);
            Vec3 way = zap.to.subtract(zap.from);
            double length = way.length();
            if (length < 0.01) continue;
            Vec3 dir = way.scale(1 / length);
            double end = zap.end >= 0 ? zap.end : zap.end == -2 ? length : IronMan.BOLT_RANGE;
            double head = Math.max(0, ClientData.ticks - zap.start + partial) * IronMan.BOLT_SPEED + 0.4;
            double tail = head - 0.7; // a short bolt, not a beam
            if (tail >= end) continue;
            Vec3 from = zap.from.add(dir.scale(Math.max(0, tail))), to = zap.from.add(dir.scale(Math.min(head, end)));
            var glow = Quads.glow(buffers);
            Quads.glowBar(pose, glow, from, to, 0.035, 0.035, 0xF0FDFF, 1f, 1f);
            Quads.glowBar(pose, glow, from, to, 0.09, 0.09, 0x3FA0FF, 0.5f, 0.5f);
        }
        for (var p : mc.level.players()) {
            ClientData.Act act = ClientData.act(p);
            if (act != null && act.type() == Abilities.ANIM_LASERS) wristLasers(mc, pose, buffers, p, act, partial);
            if (act != null && act.type() == Abilities.ANIM_LAND) shockwave(pose, buffers, p, act, partial);
            if (act == null || act.type() != Abilities.ANIM_UNIBEAM) continue;
            float t = ClientData.ticks - act.start() + partial;
            Vec3 look = p.getViewVector(partial);
            Vec3 chest;
            if (Hands.firstPersonEntity(p)) {
                var cam = mc.gameRenderer.getMainCamera();
                Vec3 up = new Vec3(cam.getUpVector().x(), cam.getUpVector().y(), cam.getUpVector().z());
                chest = cam.getPosition().add(look.scale(0.55)).subtract(up.scale(0.55));
            } else {
                org.joml.Vector3f local = new org.joml.Vector3f(0, 0.28f, 0);
                IronClient.tilt(p, partial).transform(local);
                Vec3 front = Vec3.directionFromRotation(0, p.yBodyRot).scale(0.17);
                chest = p.getPosition(partial).add(0, 0.9, 0).add(local.x, local.y, local.z).add(front);
            }
            var glow = Quads.glow(buffers);
            if (t < IronMan.BEAM_FROM) { // gathering light
                float k = t / IronMan.BEAM_FROM;
                if (Hands.firstPersonEntity(p)) continue; // it gathers below your view
                double size = 0.04 + k * 0.22;
                Quads.glowBar(pose, glow, chest, chest.add(look.scale(0.05)), size, size, 0xE8FBFF, 0.95f, 0.95f);
                Quads.glowBar(pose, glow, chest, chest.add(look.scale(0.03)), size * 1.9, size * 1.9, 0x3FA0FF,
                        0.4f * k, 0.4f * k);
            } else if (t < IronMan.BEAM_TO) {
                Vec3 eye = p.getEyePosition(partial);
                var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(look.scale(40)),
                        net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, p));
                Vec3 end = hit.getLocation();
                double pulse = 1 + Math.sin(t * 2.4) * 0.12;
                double near = Hands.firstPersonEntity(p) ? 0.35 : 1; // thin where it starts under your eyes
                Quads.glowBar(pose, glow, chest, end, 0.1 * pulse * near, 0.22 * pulse, 0xF4FEFF, 1f, 1f);
                Quads.glowBar(pose, glow, chest, end, 0.22 * pulse * near, 0.5 * pulse, 0x3FA0FF, 0.5f, 0.5f);
            }
        }
    }

    /** Two red cutting beams from the wrists, going round, with a fading trail behind them. */
    private static void wristLasers(Minecraft mc, PoseStack pose, MultiBufferSource buffers,
                                    net.minecraft.client.player.AbstractClientPlayer p, ClientData.Act act,
                                    float partial) {
        float t = ClientData.ticks - act.start() + partial;
        if (t < IronMan.CUT_FROM || t > IronMan.CUT_TO) return;
        float base = LASER_YAW.computeIfAbsent(act, a -> p.getViewYRot(1));
        Vec3 middle = p.getPosition(partial).add(0, 1.3, 0);
        var glow = Quads.glow(buffers);
        for (int ghost = 4; ghost >= 0; ghost--) {
            float angle = base + IronMan.spin(t - ghost * 0.45f);
            float alpha = ghost == 0 ? 1 : 0.28f * (1 - ghost / 5f);
            for (int side : new int[]{90, -90}) {
                Vec3 dir = Vec3.directionFromRotation(0, angle + side);
                Vec3 wrist = middle.add(dir.scale(0.7));
                var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(middle,
                        middle.add(dir.scale(IronMan.CUT_REACH)), net.minecraft.world.level.ClipContext.Block.COLLIDER,
                        net.minecraft.world.level.ClipContext.Fluid.NONE, p));
                Vec3 end = hit.getLocation();
                if (ghost == 0) Quads.glowBar(pose, glow, wrist, end, 0.03, 0.03, 0xFFF0EE, 1f, 1f);
                Quads.glowBar(pose, glow, wrist, end, 0.09, 0.07, 0xFF2418, 0.75f * alpha, 0.55f * alpha);
                if (ghost == 0 && hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
                    mc.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, end.x, end.y, end.z,
                            0, 0.02, 0);
                }
            }
        }
    }

    private static final java.util.Map<ClientData.Act, Float> LASER_YAW = new java.util.WeakHashMap<>();

    /** A ring of force racing out across the floor from a hero landing. */
    private static void shockwave(PoseStack pose, MultiBufferSource buffers, Entity p, ClientData.Act act,
                                  float partial) {
        float t = (ClientData.ticks - act.start() + partial - 1) / 9f;
        if (t < 0 || t > 1) return;
        var glow = Quads.glow(buffers);
        Vec3 middle = p.getPosition(partial).add(0, 0.08, 0);
        double radius = 0.4 + Math.sqrt(t) * 3.2;
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI / 16, b = (i + 1) * Math.PI / 16;
            Quads.glowBar(pose, glow, middle.add(Math.cos(a) * radius, 0, Math.sin(a) * radius),
                    middle.add(Math.cos(b) * radius, 0, Math.sin(b) * radius), 0.16 * (1 - t), 0.16 * (1 - t),
                    0xDDEEFF, 0.8f * (1 - t), 0.8f * (1 - t));
        }
    }

    /** How much web the creature has: above its head like a name tag, a bit to the right. */
    private static void fillCircle(Minecraft mc, PoseStack pose, MultiBufferSource buffers, Entity e, int hits, float partial) {
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 left = new Vec3(camera.getLeftVector().x(), camera.getLeftVector().y(), camera.getLeftVector().z());
        Vec3 up = new Vec3(camera.getUpVector().x(), camera.getUpVector().y(), camera.getUpVector().z());
        Vec3 c = e.getPosition(partial).add(0, e.getBbHeight() + 0.55, 0).add(left.scale(-(e.getBbWidth() / 2 + 0.4)));
        Vec3 r = left.scale(-0.27), u = up.scale(0.27);
        ResourceLocation texture = new ResourceLocation(CraftwarsMod.ID, "textures/ring_" + Math.min(hits, 7) + ".png");
        Quads.quad(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)),
                c.subtract(r).add(u), c.add(r).add(u), c.add(r).subtract(u), c.subtract(r).subtract(u),
                0, 0, 1, 1, Quads.FULL, 255);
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
        int[] punched = ClientData.PUNCHED.get(b.id());
        if (punched != null) {
            stage = Math.max(stage, Math.min(4, punched[0]));
            float since = ClientData.ticks - punched[1] + partial;
            if (since < 10) {
                double wobble = Math.sin(since * 2.2) * (1 - since / 10) * 0.22;
                for (int i = 1; i < cols; i++) {
                    for (int j = 0; j <= rows; j++) p[i][j] = p[i][j].add(n.scale(wobble * Math.sin(Math.PI * i / cols)));
                }
            }
        }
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
            if (face != null) Quads.splat(pose, buffers, end, face, 1.0, stage);
        }
    }

    /** Cobweb glued round the feet, built like the vanilla cobweb block: flat planes and straight strands. */
    private static void wraps(Minecraft mc, PoseStack pose, MultiBufferSource buffers, LivingEntity e, float partial) {
        int stage = CocoonLayer.stage(ClientData.web(e));
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(e.getEyePosition()));
        Vec3 base = e.getPosition(partial);
        double r = e.getBbWidth() / 2 + 0.35, h = Math.min(0.8, e.getBbHeight() * 0.45);

        VertexConsumer net = Quads.net(buffers, stage);
        for (int side = -1; side <= 1; side += 2) { // two crossed upright planes
            Vec3 a = base.add(-r, 0, -r * side), b = base.add(r, 0, r * side);
            Quads.quad(pose, net, a.add(0, h, 0), b.add(0, h, 0), b, a, 0, 0, 1, 1, light, 255);
        }
        double s = r + 0.25; // square sheet on the floor
        Quads.quad(pose, net, base.add(-s, 0.02, -s), base.add(s, 0.02, -s), base.add(s, 0.02, s), base.add(-s, 0.02, s),
                0, 0, 1, 1, light, 255);

        VertexConsumer rope = Quads.rope(buffers, stage);
        double in = e.getBbWidth() / 2;
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                Quads.beam(pose, rope, base.add(in * x, h, in * z), base.add((r + 0.3) * x, 0.03, (r + 0.3) * z), 0.09, light);
            }
        }
    }
}
