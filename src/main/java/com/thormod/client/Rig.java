package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.thormod.ThorMod;
import com.thormod.deadpool.Injury.Parts;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

/**
 * A six-part blocky copy of the player (head, torso, two arms, two legs) used while maimed.
 */
public final class Rig {
    public static final ResourceLocation WHITE = ThorMod.id("textures/misc_white.png");
    private static final float SCALE = 0.9375F;

    /** One animation frame. Angles in radians unless noted. */
    public static final class Pose {
        /** hip height and distance toward the attacker in blocks; lean and roll in degrees */
        public float hip = 0.7F, fwd, pitch, roll;
        public float spine, head, headTurn;
        public float rax, raz, lax, laz;   // arms
        public float rlx, rlz, llx, llz;   // legs

        private float[] array() {
            return new float[]{hip, fwd, pitch, roll, spine, head, headTurn, rax, raz, lax, laz, rlx, rlz, llx, llz};
        }

        public static Pose mix(Pose a, Pose b, float k) {
            float[] x = a.array(), y = b.array();
            for (int i = 0; i < x.length; i++) x[i] += (y[i] - x[i]) * k;
            Pose p = new Pose();
            p.hip = x[0]; p.fwd = x[1]; p.pitch = x[2]; p.roll = x[3]; p.spine = x[4]; p.head = x[5];
            p.headTurn = x[6]; p.rax = x[7]; p.raz = x[8]; p.lax = x[9]; p.laz = x[10];
            p.rlx = x[11]; p.rlz = x[12]; p.llx = x[13]; p.llz = x[14];
            return p;
        }
    }

    public enum Bone {
        HEAD, TORSO, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG
    }

    private record Limb(ModelPart part, ModelPart layer, float px, float py, float cx) {
    }

    private static ModelPart head, hat, torso, jacket;
    private static Limb[][] limbs; // [slim ? 1 : 0][rightArm, leftArm, rightLeg, leftLeg]

    private static ModelPart box(int u, int v, float x, float y, float z, int w, int h, int d, float grow) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("p", CubeListBuilder.create().texOffs(u, v)
                .addBox(x, y, z, w, h, d, new CubeDeformation(grow)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("p");
    }

    private static Limb limb(int u, int v, int lu, int lv, float x, float y, int w, float px, float py) {
        return new Limb(box(u, v, x, y, -2, w, 12, 4, 0), box(lu, lv, x, y, -2, w, 12, 4, 0.25F),
                px, py, x + w / 2F);
    }

    private static void build() {
        if (head != null) return;
        head = box(0, 0, -4, -8, -4, 8, 8, 8, 0);
        hat = box(32, 0, -4, -8, -4, 8, 8, 8, 0.5F);
        torso = box(16, 16, -4, 0, -2, 8, 12, 4, 0);
        jacket = box(16, 32, -4, 0, -2, 8, 12, 4, 0.25F);
        limbs = new Limb[2][];
        for (int slim = 0; slim < 2; slim++) {
            int w = slim == 1 ? 3 : 4;
            limbs[slim] = new Limb[]{
                    limb(40, 16, 40, 32, slim == 1 ? -2 : -3, -2, w, -5, 2),
                    limb(32, 48, 48, 48, -1, -2, w, 5, 2),
                    limb(0, 16, 0, 32, -2, 0, 4, -1.9F, 12),
                    limb(16, 48, 0, 48, -2, 0, 4, 1.9F, 12)};
        }
    }

    public static int index(int part) {
        return part == Parts.RIGHT_ARM ? 0 : part == Parts.LEFT_ARM ? 1 : part == Parts.RIGHT_LEG ? 2 : 3;
    }

    /** Moves the stack from the entity's feet into model space (units of pixels/16, y down). */
    public static void toModel(PoseStack stack, Pose p, float yaw) {
        stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        stack.translate(0, p.hip, -p.fwd);
        stack.mulPose(Axis.XP.rotationDegrees(-p.pitch));
        stack.mulPose(Axis.ZP.rotationDegrees(p.roll));
        stack.translate(0, -0.7F, 0);
        stack.scale(-SCALE, -SCALE, SCALE);
        stack.translate(0, -1.501F, 0);
    }

    private static void upperBody(PoseStack stack, Pose p) {
        stack.translate(0, 12 / 16F, 0);
        stack.mulPose(Axis.XP.rotation(p.spine));
        stack.translate(0, -12 / 16F, 0);
    }

    private static void joint(PoseStack stack, float x, float y, float rx, float rz) {
        stack.translate(x / 16F, y / 16F, 0);
        if (rz != 0) stack.mulPose(Axis.ZP.rotation(rz));
        if (rx != 0) stack.mulPose(Axis.XP.rotation(rx));
    }

    /** Where a part attaches, relative to the entity's feet. */
    public static float[] attachment(Pose p, float yaw, int part) {
        build();
        PoseStack stack = new PoseStack();
        toModel(stack, p, yaw);
        float x = 0, y = 0;
        if (part == Parts.HEAD) {
            upperBody(stack, p);
        } else {
            Limb l = limbs[0][index(part)];
            if (index(part) < 2) upperBody(stack, p);
            x = l.px();
            y = l.py();
        }
        Vector4f v = new Vector4f(x / 16F, y / 16F, 0, 1).mul(stack.last().pose());
        return new float[]{v.x, v.y, v.z};
    }

    public static final class Skin {
        final MultiBufferSource buffers;
        final ResourceLocation texture;
        final boolean slim;
        final int light;
        /** colour multiplier, for soot and frost */
        public float r = 1, g = 1, b = 1;

        public Skin(MultiBufferSource buffers, ResourceLocation texture, boolean slim, int light) {
            this.buffers = buffers;
            this.texture = texture;
            this.slim = slim;
            this.light = light;
        }

        // Fetched each time: asking for another render type can end the previous builder.
        private VertexConsumer out() {
            return buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        }

        private void draw(PoseStack stack, ModelPart part) {
            part.render(stack, out(), light, OverlayTexture.NO_OVERLAY, r, g, b, 1);
        }
    }

    public static void draw(PoseStack stack, Skin skin, Pose p, float yaw, float[] growth) {
        draw(stack, skin, p, yaw, growth, null);
    }

    /**
     * @param growth size of each part 0..1, indexed head, rightArm, leftArm, rightLeg, leftLeg
     * @param onHead draws things stuck in the head, in head space (y down, front is -z)
     */
    public static void draw(PoseStack stack, Skin skin, Pose p, float yaw, float[] growth,
                            Consumer<PoseStack> onHead) {
        build();
        stack.pushPose();
        toModel(stack, p, yaw);

        stack.pushPose();
        upperBody(stack, p);
        skin.draw(stack, torso);
        skin.draw(stack, jacket);
        stack.pushPose();
        stack.mulPose(Axis.YP.rotation(p.headTurn));
        stack.mulPose(Axis.XP.rotation(p.head));
        if (growth[0] > 0.02F) {
            stack.scale(growth[0], growth[0], growth[0]);
            skin.draw(stack, head);
            skin.draw(stack, hat);
            if (onHead != null) onHead.accept(stack);
        }
        stack.popPose();
        limbAt(stack, skin, p.rax, p.raz, 0, growth[1]);
        limbAt(stack, skin, p.lax, p.laz, 1, growth[2]);
        stack.popPose();

        limbAt(stack, skin, p.rlx, p.rlz, 2, growth[3]);
        limbAt(stack, skin, p.llx, p.llz, 3, growth[4]);
        stack.popPose();
    }

    private static void limbAt(PoseStack stack, Skin skin, float x, float z, int index, float growth) {
        Limb l = limbs[skin.slim ? 1 : 0][index];
        stack.pushPose();
        joint(stack, l.px(), l.py(), x, z);
        if (growth < 0.999F) {
            stud(stack, skin, l.cx() / 16F, 0, 0);
            if (growth <= 0.02F) {
                stack.popPose();
                return;
            }
            float width = 0.5F + 0.5F * growth;
            stack.scale(width, growth, width);
        }
        skin.draw(stack, l.part());
        skin.draw(stack, l.layer());
        stack.popPose();
    }

    /** Draws one part pointing from {@code a} to {@code b}, squashed to {@code size} of its length. */
    public static void bone(PoseStack stack, Skin skin, Bone bone, Vec3 a, Vec3 b, Vec3 side, float size) {
        build();
        if (size <= 0.02F) return;
        Vector3f y = new Vector3f((float) (b.x - a.x), (float) (b.y - a.y), (float) (b.z - a.z));
        if (y.lengthSquared() < 1.0E-6F) return;
        y.normalize();
        if (bone == Bone.HEAD) y.negate(); // the head is modelled upward from the neck
        Vector3f x = new Vector3f((float) side.x, (float) side.y, (float) side.z);
        x.sub(new Vector3f(y).mul(x.dot(y)));
        if (x.lengthSquared() < 1.0E-6F) x.set(y.z, y.x, y.y);
        x.normalize();
        Vector3f z = new Vector3f(x).cross(y);
        stack.pushPose();
        stack.translate(a.x, a.y, a.z);
        stack.mulPose(new Quaternionf().setFromNormalized(new Matrix3f(x, y, z)));
        stack.scale(SCALE, SCALE, SCALE);
        if (size < 0.999F) stack.scale(0.5F + 0.5F * size, size, 0.5F + 0.5F * size);
        if (bone == Bone.TORSO) {
            skin.draw(stack, torso);
            skin.draw(stack, jacket);
        } else if (bone == Bone.HEAD) {
            skin.draw(stack, head);
            skin.draw(stack, hat);
        } else {
            Limb l = limbs[skin.slim ? 1 : 0][bone.ordinal() - Bone.RIGHT_ARM.ordinal()];
            boolean arm = bone == Bone.RIGHT_ARM || bone == Bone.LEFT_ARM;
            stack.translate(-l.cx() / 16F, arm ? 2 / 16F : 0, 0);
            skin.draw(stack, l.part());
            skin.draw(stack, l.layer());
        }
        stack.popPose();
    }

    /** A whole limb (or head) on its own, drawn about its middle. */
    public static void drawPiece(PoseStack stack, Skin skin, int part) {
        Bone bone = boneOf(part);
        double half = part == Parts.HEAD ? 0.23 : 0.35;
        Vec3 top = new Vec3(0, half, 0), bottom = new Vec3(0, -half, 0);
        if (part == Parts.HEAD) bone(stack, skin, bone, bottom, top, new Vec3(-1, 0, 0), 1);
        else bone(stack, skin, bone, top, bottom, new Vec3(-1, 0, 0), 1);
    }

    public static Bone boneOf(int part) {
        return part == Parts.HEAD ? Bone.HEAD : part == Parts.RIGHT_ARM ? Bone.RIGHT_ARM
                : part == Parts.LEFT_ARM ? Bone.LEFT_ARM : part == Parts.RIGHT_LEG ? Bone.RIGHT_LEG : Bone.LEFT_LEG;
    }

    /** Toy-figure socket where a part is missing: a plain peg, nothing gory. */
    private static void stud(PoseStack stack, Skin skin, float x, float y, float z) {
        VertexConsumer out = skin.buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        cube(stack, out, x, y, z, 1.6F / 16F, 0.5F / 16F, 1.6F / 16F, 0xD9D9E0, skin.light);
        cube(stack, out, x, y, z, 0.8F / 16F, 0.9F / 16F, 0.8F / 16F, 0x9A9AA8, skin.light);
    }

    public static void cube(PoseStack stack, VertexConsumer out, float x, float y, float z,
                            float hx, float hy, float hz, int color, int light) {
        Matrix4f m = stack.last().pose();
        Matrix3f n = stack.last().normal();
        float[][] c = {
                {x - hx, y - hy, z - hz}, {x + hx, y - hy, z - hz}, {x + hx, y + hy, z - hz}, {x - hx, y + hy, z - hz},
                {x - hx, y - hy, z + hz}, {x + hx, y - hy, z + hz}, {x + hx, y + hy, z + hz}, {x - hx, y + hy, z + hz}};
        int[][] faces = {{0, 1, 2, 3}, {5, 4, 7, 6}, {4, 0, 3, 7}, {1, 5, 6, 2}, {3, 2, 6, 7}, {4, 5, 1, 0}};
        float[] shade = {0.85F, 0.85F, 0.7F, 0.7F, 1.0F, 0.6F};
        for (int f = 0; f < 6; f++) {
            int r = (int) ((color >> 16 & 255) * shade[f]);
            int g = (int) ((color >> 8 & 255) * shade[f]);
            int b = (int) ((color & 255) * shade[f]);
            for (int i : faces[f]) {
                out.vertex(m, c[i][0], c[i][1], c[i][2]).color(r, g, b, 255).uv(0.5F, 0.5F)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, 0, 1, 0).endVertex();
            }
        }
    }

    private static float hash(int n) {
        float v = Mth.sin(n * 12.9898F) * 43758.547F;
        return v - Mth.floor(v);
    }

    /** A cartoon stretch: a few blocky strings that thin out, snap and spring back. */
    public static void strands(PoseStack stack, MultiBufferSource buffers, float[] from, float[] to, float pull,
                               float sinceBreak, int color, int light, int seed) {
        if (sinceBreak >= 10) return;
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (int k = 0; k < 4; k++) {
            float ox = (k % 2 == 0 ? -1 : 1) * 0.06F;
            float oz = (k / 2 == 0 ? -1 : 1) * 0.05F;
            boolean snapped = sinceBreak >= 0 || pull > 0.75F + 0.25F * hash(seed + k);
            float recoil = sinceBreak >= 0 ? Math.max(0, 1 - sinceBreak / 10F) : 0.5F;
            for (int i = 0; i <= 10; i++) {
                float u = i / 10F;
                if (snapped && u > recoil * 0.5F && u < 1 - recoil * 0.5F) continue;
                float droop = Mth.sin(u * Mth.PI) * 0.12F * pull;
                float size = 0.045F * (1 - 0.6F * Mth.sin(u * Mth.PI) * pull);
                cube(stack, out, Mth.lerp(u, from[0], to[0]) + ox, Mth.lerp(u, from[1], to[1]) - droop,
                        Mth.lerp(u, from[2], to[2]) + oz, size, size, size, color, light);
            }
        }
    }
}
