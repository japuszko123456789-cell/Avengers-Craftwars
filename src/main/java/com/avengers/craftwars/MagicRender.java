package com.avengers.craftwars;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

/** Doctor Strange's magic in the world: real shapes with textures, lit from within. */
public final class MagicRender {
    private static final RenderType DISC = glowing("disc"), SWIRL = glowing("swirl"), BAND = glowing("band"),
            TIME = glowing("timering"), CLOCK = glowing("clock"), GEM = glowing("gem");
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final int ORANGE = 0xFF8A1E, GOLD = 0xFFD870;
    private static MultiBufferSource.BufferSource own;

    private static RenderType glowing(String name) {
        return RenderType.entityTranslucentEmissive(
                new ResourceLocation(CraftwarsMod.ID, "textures/magic/" + name + ".png"));
    }

    public static void render(PoseStack pose, Vec3 camera, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (own == null) own = MultiBufferSource.immediate(new BufferBuilder(1 << 18));
        float time = ClientData.ticks + partial;
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        for (Magic.Gate gate : Magic.GATES.values()) gate(mc, pose, camera, gate, partial, time);
        for (Player p : mc.level.players()) {
            ClientData.Act act = ClientData.act(p);
            if (act != null && act.type() == Strange.ANIM_SHIELD && Power.isStrange(p) && !p.isInvisible()) {
                shield(pose, p, act, partial, time);
            }
        }
        Magic.STOPS.forEach((caster, stop) -> stop(mc, pose, caster, stop, partial, time));
        Magic.BANDS.forEach((caster, bound) -> bands(mc, pose, caster, bound, partial, time));
        own.endBatch();
        pose.popPose();
    }

    // ---- portal ----

    private static void gate(Minecraft mc, PoseStack pose, Vec3 camera, Magic.Gate gate, float partial, float time) {
        double r = gate.radius(partial);
        if (r < 0.02) return;
        Vec3 c = gate.at;
        Vec3 ahead = Vec3.atLowerCornerOf(gate.facing.getNormal());
        Vec3 u = Vec3.atLowerCornerOf(gate.facing.getClockWise().getNormal());
        boolean front = camera.subtract(c).dot(ahead) < 0;
        float open = Mth.clamp((float) (r / Strange.PORTAL_RADIUS), 0, 1);

        boolean window = front && gate.blocks != null && mc.getMainRenderTarget().isStencilEnabled()
                && !Minecraft.useShaderTransparency();
        if (window) view(mc, pose, gate, c, u, r, partial);

        VertexConsumer out = own.getBuffer(SWIRL);
        // the sheet of orange light: thin over the view, thick when there is none
        int alpha = window ? (int) (60 + 120 * (1 - open)) : 235;
        disc(pose, out, c.subtract(ahead.scale(0.01)), u, UP, r, time * 0.09, 0xFFFFFF, alpha);
        if (!window) disc(pose, out, c.subtract(ahead.scale(0.02)), u, UP, r * 0.7, -time * 0.16, 0xFFFFFF, 200);
        rim(pose, Quads.glow(own), c, u, ahead, r, time, open);
    }

    /** The other side, seen through a round hole: mark the hole, empty it, build the far blocks inside. */
    private static void view(Minecraft mc, PoseStack pose, Magic.Gate gate, Vec3 c, Vec3 u, double r, float partial) {
        own.endBatch();
        Matrix4f m = pose.last().pose();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GL11.glStencilMask(0xFF);
        GL11.glClearStencil(0);
        GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);

        GL11.glStencilFunc(GL11.GL_ALWAYS, 1, 0xFF);
        GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(false);
        hole(m, c, u, r, 0, 0, 0);

        GL11.glStencilMask(0);
        GL11.glStencilFunc(GL11.GL_EQUAL, 1, 0xFF);
        Vec3 sky = mc.level.getSkyColor(mc.gameRenderer.getMainCamera().getPosition(), partial);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        GL11.glDepthRange(1, 1); // as far away as it gets, so the far blocks can be drawn over it
        hole(m, c, u, r, (float) sky.x, (float) sky.y, (float) sky.z);
        GL11.glDepthRange(0, 1);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);

        pose.pushPose();
        pose.translate(c.x, c.y, c.z);
        Matrix4f placed = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        pose.popPose();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        RenderSystem.setShader(GameRenderer::getPositionColorTexShader);
        gate.blocks.bind();
        gate.blocks.drawWithShader(placed, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
        if (gate.liquids != null) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            gate.liquids.bind();
            gate.liquids.drawWithShader(placed, RenderSystem.getProjectionMatrix(), RenderSystem.getShader());
            RenderSystem.disableBlend();
        }
        VertexBuffer.unbind();

        // seal the hole at its own depth so nothing behind it draws over the view
        RenderSystem.disableCull();
        RenderSystem.colorMask(false, false, false, false);
        RenderSystem.depthMask(true);
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        hole(m, c, u, r, 0, 0, 0);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.colorMask(true, true, true, true);
        GL11.glStencilMask(0xFF);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        RenderSystem.enableCull();
    }

    private static void hole(Matrix4f m, Vec3 c, Vec3 u, double r, float red, float green, float blue) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().getBuilder();
        b.begin(VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
        b.vertex(m, (float) c.x, (float) c.y, (float) c.z).color(red, green, blue, 1f).endVertex();
        for (int i = 0; i <= 64; i++) {
            double a = i * Math.PI * 2 / 64;
            Vec3 p = c.add(u.scale(Math.cos(a) * r)).add(0, Math.sin(a) * r, 0);
            b.vertex(m, (float) p.x, (float) p.y, (float) p.z).color(red, green, blue, 1f).endVertex();
        }
        BufferUploader.drawWithShader(b.end());
    }

    private static double hash(int i, int salt) {
        double s = Math.sin(i * 127.1 + salt * 311.7) * 43758.5453;
        return s - Math.floor(s);
    }

    /** A burning ring with sparks flung off it as it spins, like a sling ring cuts. */
    private static void rim(PoseStack pose, VertexConsumer out, Vec3 c, Vec3 u, Vec3 ahead, double r, float time,
                            float open) {
        int n = 72;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            double wa = r * (1 + Math.sin(a * 7 + time * 0.9) * 0.012), wb = r * (1 + Math.sin(b * 7 + time * 0.9) * 0.012);
            Vec3 p = around(c, u, a, wa), q = around(c, u, b, wb);
            Quads.glowBar(pose, out, p, q, 0.045, 0.045, GOLD, 1f, 1f);
            Quads.glowBar(pose, out, p, q, 0.13, 0.13, ORANGE, 0.45f, 0.45f);
            if (Math.floorMod(i + (int) (time * 1.5), 9) < 5) {
                Quads.glowBar(pose, out, around(c, u, a, wa * 1.08), around(c, u, b, wb * 1.08), 0.025, 0.025,
                        ORANGE, 0.9f, 0.9f);
            }
        }
        int sparks = 50 + (int) (150 * open);
        for (int i = 0; i < sparks; i++) {
            double life = (time * (0.045 + hash(i, 1) * 0.06) + hash(i, 2)) % 1;
            double a = hash(i, 3) * Math.PI * 2 + time * 0.24;
            Vec3 out2 = around(Vec3.ZERO, u, a, 1), along = around(Vec3.ZERO, u, a + Math.PI / 2, 1);
            double reach = (0.35 + hash(i, 4) * 0.8) * (0.4 + 0.6 * open);
            Vec3 head = around(c, u, a, r)
                    .add(along.scale(life * reach))
                    .add(out2.scale(life * life * reach * 0.6))
                    .add(ahead.scale((hash(i, 5) - 0.5) * 0.5 * life))
                    .add(0, -life * life * 0.35, 0);
            Vec3 tail = head.subtract(along.scale(0.04 + 0.2 * (1 - life))).add(out2.scale(-life * 0.06));
            float fade = (float) (1 - life);
            Quads.glowBar(pose, out, tail, head, 0.008, 0.028, i % 3 == 0 ? 0xFFF2B0 : ORANGE, 0f, fade);
        }
    }

    private static Vec3 around(Vec3 c, Vec3 u, double a, double r) {
        return c.add(u.x * Math.cos(a) * r, Math.sin(a) * r, u.z * Math.cos(a) * r);
    }

    // ---- shield ----

    private static void shield(PoseStack pose, Player p, ClientData.Act act, float partial, float time) {
        float t = ClientData.ticks - act.start() + partial;
        float k = IronClient.window(t, 0, 5, act.length() - 6, act.length());
        if (k <= 0.02f) return;
        boolean first = Hands.firstPersonEntity(p);
        float yaw = p.getViewYRot(partial);
        Vec3 look = p.getViewVector(partial);
        Vec3 ahead = Vec3.directionFromRotation(0, yaw);
        Vec3 u = new Vec3(-ahead.z, 0, ahead.x);
        Vec3 v = u.cross(look).normalize();
        Vec3 eye = p.getEyePosition(partial);
        Vec3 c = first ? eye.add(look.scale(1.7)).add(v.scale(-0.3)) : eye.add(0, -0.4, 0).add(look.scale(1.25));
        double r = (first ? 0.85 : 1.05) * k, spin = time * 0.06;
        int alpha = first ? 120 : 235;
        VertexConsumer disc = own.getBuffer(DISC);
        disc(pose, disc, c, u, v, r, spin, 0xFFFFFF, alpha);
        disc(pose, disc, c.add(look.scale(0.12)), u, v, r * 0.62, -spin * 1.8, 0xFFFFFF, alpha);
        VertexConsumer glow = Quads.glow(own);
        int n = 48;
        for (int i = 0; i < n; i++) { // a solid rim with some depth to it
            double a = i * Math.PI * 2 / n, b = (i + 1) * Math.PI * 2 / n;
            for (double deep : new double[]{-0.035, 0.035}) {
                Quads.glowBar(pose, glow, turned(c, u, v, a, r * 1.03).add(look.scale(deep)),
                        turned(c, u, v, b, r * 1.03).add(look.scale(deep)), 0.028, 0.028, ORANGE, 0.95f, 0.95f);
            }
        }
        VertexConsumer gem = own.getBuffer(GEM);
        for (int i = 0; i < 6; i++) {
            double a = -spin * 1.4 + i * Math.PI / 3;
            stone(pose, gem, turned(c, u, v, a, r * 1.03), 0.055 * k, a, GOLD);
        }
    }

    private static Vec3 turned(Vec3 c, Vec3 u, Vec3 v, double a, double r) {
        return c.add(u.scale(Math.cos(a) * r)).add(v.scale(Math.sin(a) * r));
    }

    // ---- time stone ----

    private static void stop(Minecraft mc, PoseStack pose, int caster, Magic.Stop stop, float partial, float time) {
        float age = time - stop.start;
        float fade = Mth.clamp((stop.until - 5 - time) / 10f, 0, 1);
        double grow = 1 - Math.pow(1 - Math.min(1, age / 12), 3);
        Vec3 x = new Vec3(1, 0, 0), z = new Vec3(0, 0, 1);
        Vec3 floor = stop.at.add(0, 0.06, 0);
        VertexConsumer clock = own.getBuffer(CLOCK);
        disc(pose, clock, floor, x, z, Strange.TIME_RADIUS * grow, -age * 0.004, 0xFFFFFF, (int) (170 * fade));
        disc(pose, clock, floor.add(0, 0.03, 0), x, z, 2.2 * grow, age * 0.05, 0xFFFFFF, (int) (230 * fade));
        if (age < 14) { // the wave that stops everything it passes
            ribbon(pose, own.getBuffer(TIME), stop.at.add(0, 1, 0), x, z, UP,
                    Strange.TIME_RADIUS * age / 14, 0.8 * (1 - age / 14) + 0.1, 24, 0, 0xFFFFFF, 220);
        }
        if (mc.level.getEntity(caster) instanceof Player p && !p.isInvisible()) {
            boolean first = Hands.firstPersonEntity(p);
            Vec3 look = first ? p.getViewVector(partial) : Vec3.directionFromRotation(0, p.getViewYRot(partial));
            Vec3 c = first ? p.getEyePosition(partial).add(look.scale(1.0)).add(0, -0.45, 0)
                    : p.getPosition(partial).add(0, 1.15, 0).add(look.scale(0.75));
            double s = (first ? 0.5 : 1) * fade;
            stone(pose, own.getBuffer(GEM), c.add(0, Math.sin(age * 0.2) * 0.02, 0), 0.11 * s, age * 0.15, 0x50FF90);
            VertexConsumer ring = own.getBuffer(TIME);
            for (int i = 0; i < 3; i++) { // rings turning on three axes
                double turn = age * (0.11 + i * 0.04) + i * 2.1;
                Vec3 a = new Vec3(Math.cos(turn), 0, Math.sin(turn));
                Vec3 b = i == 0 ? UP : new Vec3(-a.z * Math.sin(turn), Math.cos(turn), a.x * Math.sin(turn));
                ribbon(pose, ring, c, a, b, a.cross(b).normalize(), (0.22 + i * 0.09) * s, 0.028 * s, 3 + i, turn,
                        0xFFFFFF, 240);
            }
        }
        VertexConsumer ring = own.getBuffer(TIME);
        for (int id : stop.entities) {
            Entity e = mc.level.getEntity(id);
            if (e == null || !e.isAlive()) continue;
            Vec3 mid = e.position().add(0, e.getBbHeight() * 0.55, 0);
            double r = e.getBbWidth() * 0.75 + 0.2, tilt = 0.25 * Math.sin(id);
            Vec3 a = new Vec3(Math.cos(tilt), Math.sin(tilt), 0);
            ribbon(pose, ring, mid, a, z, a.cross(z).normalize(), r, 0.06, 4, age * 0.03 + id, 0xFFFFFF,
                    (int) (200 * fade * Math.min(1, age / 8)));
        }
    }

    // ---- crimson bands ----

    private static void bands(Minecraft mc, PoseStack pose, int caster, Magic.Bound bound, float partial, float time) {
        Entity e = mc.level.getEntity(bound.target);
        if (e == null || !e.isAlive()) return;
        float age = time - bound.start;
        Vec3 feet = e.getPosition(partial);
        double h = e.getBbHeight(), width = e.getBbWidth();
        double tight = Math.min(1, age / 9);
        double r = (width * 0.62 + 0.1) * (1 + 2.2 * (1 - tight) * (1 - tight));
        double half = Mth.clamp(width * 0.11, 0.05, 0.22);
        VertexConsumer out = own.getBuffer(BAND);
        double[][] wraps = {{0.28, 0.22, 0.4}, {0.5, -0.3, 2.3}, {0.72, 0.18, 4.4}};
        for (double[] wrap : wraps) {
            double lean = wrap[1], face = wrap[2];
            Vec3 a = new Vec3(Math.cos(face), Math.sin(lean), Math.sin(face)).normalize();
            Vec3 b = new Vec3(-Math.sin(face), 0, Math.cos(face));
            Vec3 w = a.cross(b).normalize();
            Vec3 c = feet.add(0, h * wrap[0], 0);
            int repeat = (int) Math.max(3, r * Math.PI * 2 / 0.55);
            double spin = (1 - tight) * 5 + face;
            ribbon(pose, out, c, a, b, w, r, half, repeat, spin, 0xFFFFFF, 255);
            ribbon(pose, out, c, a, b, w, r + 0.045, half * 0.8, repeat, spin, 0xFFFFFF, 255);
            VertexConsumer edge = Quads.glow(own);
            for (int i = 0; i < 24; i++) {
                double p = i * Math.PI / 12, q = (i + 1) * Math.PI / 12;
                for (double side : new double[]{half, -half}) {
                    Vec3 from = c.add(a.scale(Math.cos(p) * (r + 0.025))).add(b.scale(Math.sin(p) * (r + 0.025))).add(w.scale(side));
                    Vec3 to = c.add(a.scale(Math.cos(q) * (r + 0.025))).add(b.scale(Math.sin(q) * (r + 0.025))).add(w.scale(side));
                    Quads.glowBar(pose, edge, from, to, 0.025, 0.025, 0xFF3B30, 0.9f, 0.9f);
                }
            }
            out = own.getBuffer(BAND);
        }
        if (age < 12 && mc.level.getEntity(caster) instanceof Player p) { // thrown from both hands
            VertexConsumer glow = Quads.glow(own);
            float alpha = 1 - age / 12;
            Vec3 end = feet.add(0, h * 0.55, 0);
            for (int hand = 0; hand < 2; hand++) {
                Vec3 from = Hands.world(p, hand == 0, partial);
                Vec3 last = from;
                double reach = Math.min(1, age / 4);
                for (int i = 1; i <= 16; i++) {
                    double k = i / 16.0 * reach;
                    Vec3 next = from.lerp(end, k).add(0, Math.sin(k * Math.PI * 2 + age + hand * 3) * 0.2 * Math.sin(k * Math.PI), 0);
                    Quads.glowBar(pose, glow, last, next, 0.07, 0.07, 0xD0101F, alpha, alpha);
                    Quads.glowBar(pose, glow, last, next, 0.022, 0.022, GOLD, alpha, alpha);
                    last = next;
                }
            }
        }
    }

    // ---- shapes ----

    private static void vertex(PoseStack pose, VertexConsumer out, Vec3 p, float u, float v, int rgb, int alpha) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, alpha)
                .uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(Quads.FULL)
                .normal(pose.last().normal(), 0, 1, 0).endVertex();
    }

    private static void tex(PoseStack pose, VertexConsumer out, Vec3 a, Vec3 b, Vec3 c, Vec3 d,
                            float u0, float v0, float u1, float v1, int rgb, int alpha) {
        vertex(pose, out, a, u0, v0, rgb, alpha);
        vertex(pose, out, b, u1, v0, rgb, alpha);
        vertex(pose, out, c, u1, v1, rgb, alpha);
        vertex(pose, out, d, u0, v1, rgb, alpha);
    }

    /** A textured square turned by spin in the plane of u and v. */
    private static void disc(PoseStack pose, VertexConsumer out, Vec3 c, Vec3 u, Vec3 v, double r, double spin,
                             int rgb, int alpha) {
        double cos = Math.cos(spin) * r, sin = Math.sin(spin) * r;
        Vec3 x = u.scale(cos).add(v.scale(sin)), y = v.scale(cos).subtract(u.scale(sin));
        tex(pose, out, c.subtract(x).add(y), c.add(x).add(y), c.add(x).subtract(y), c.subtract(x).subtract(y),
                0, 0, 1, 1, rgb, alpha);
    }

    /** A textured band round a circle in the plane of a and b, as tall as half on each side along w. */
    private static void ribbon(PoseStack pose, VertexConsumer out, Vec3 c, Vec3 a, Vec3 b, Vec3 w, double r,
                               double half, int repeat, double spin, int rgb, int alpha) {
        int n = 36;
        Vec3 lift = w.scale(half);
        for (int i = 0; i < n; i++) {
            double p = spin + i * Math.PI * 2 / n, q = spin + (i + 1) * Math.PI * 2 / n;
            Vec3 from = c.add(a.scale(Math.cos(p) * r)).add(b.scale(Math.sin(p) * r));
            Vec3 to = c.add(a.scale(Math.cos(q) * r)).add(b.scale(Math.sin(q) * r));
            tex(pose, out, from.add(lift), to.add(lift), to.subtract(lift), from.subtract(lift),
                    i * repeat / (float) n, 0, (i + 1) * repeat / (float) n, 1, rgb, alpha);
        }
    }

    /** An eight sided cut stone, turning. */
    private static void stone(PoseStack pose, VertexConsumer out, Vec3 c, double size, double turn, int rgb) {
        Vec3 top = c.add(0, size * 1.4, 0), bottom = c.add(0, -size * 1.4, 0);
        for (int i = 0; i < 4; i++) {
            double a = turn + i * Math.PI / 2, b = a + Math.PI / 2;
            Vec3 p = c.add(Math.cos(a) * size, 0, Math.sin(a) * size), q = c.add(Math.cos(b) * size, 0, Math.sin(b) * size);
            int shade = i % 2 == 0 ? rgb : (rgb >> 1 & 0x7F7F7F) + (rgb >> 2 & 0x3F3F3F);
            tex(pose, out, top, top, q, p, 0, 0, 1, 1, rgb, 255);
            tex(pose, out, p, q, bottom, bottom, 0, 0, 1, 1, shade, 255);
        }
    }
}
