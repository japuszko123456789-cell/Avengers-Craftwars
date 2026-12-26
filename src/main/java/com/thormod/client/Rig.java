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
 * A jointed copy of the player model (knees and elbows) used while maimed, plus the small voxel
 * boxes used for stumps and stretchy strands.
 */
public final class Rig {
    public static final ResourceLocation WHITE = ThorMod.id("textures/misc_white.png");
    private static final float SCALE = 0.9375F;

    /** One animation frame. Angles in radians unless noted. */
    public static final class Pose {
        /** height of the hips above the ground in blocks, forward lean and roll in degrees */
        public float hip = 0.7F, pitch, roll;
        public float spine, head, headTurn;
        public float rax, raz, rel, lax, laz, lel;  // arms: shoulder x, shoulder z, elbow
        public float rlx, rlz, rkn, llx, llz, lkn;  // legs: hip x, hip z, knee
        public float rks, lks;                      // sideways knee bend, for breaks

        private float[] array() {
            return new float[]{hip, pitch, roll, spine, head, headTurn, rax, raz, rel, lax, laz, lel,
                    rlx, rlz, rkn, llx, llz, lkn, rks, lks};
        }

        public static Pose mix(Pose a, Pose b, float k) {
            float[] x = a.array(), y = b.array();
            for (int i = 0; i < x.length; i++) x[i] += (y[i] - x[i]) * k;
            Pose p = new Pose();
            p.hip = x[0]; p.pitch = x[1]; p.roll = x[2]; p.spine = x[3]; p.head = x[4]; p.headTurn = x[5];
            p.rax = x[6]; p.raz = x[7]; p.rel = x[8]; p.lax = x[9]; p.laz = x[10]; p.lel = x[11];
            p.rlx = x[12]; p.rlz = x[13]; p.rkn = x[14]; p.llx = x[15]; p.llz = x[16]; p.lkn = x[17];
            p.rks = x[18]; p.lks = x[19];
            return p;
        }
    }

    private record Limb(ModelPart upper, ModelPart upperLayer, ModelPart lower, ModelPart lowerLayer,
                        float px, float py, float jx, float jy) {
    }

    private static ModelPart head, hat, torso, jacket;
    private static Limb[][] limbs; // [slim ? 1 : 0][rightArm, leftArm, rightLeg, leftLeg]

    private static ModelPart box(int u, int v, float x, float y, float z, int w, int h, int d, float grow) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("p", CubeListBuilder.create().texOffs(u, v)
                .addBox(x, y, z, w, h, d, new CubeDeformation(grow)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("p");
    }

    private static Limb limb(int u, int v, int lu, int lv, float x, int w, float px, float py,
                             float jx, float jy, float lx, float ly) {
        return new Limb(box(u, v, x, ly, -2, w, 6, 4, 0), box(lu, lv, x, ly, -2, w, 6, 4, 0.25F),
                box(u, v + 6, lx, 0, -2, w, 6, 4, -0.02F), box(lu, lv + 6, lx, 0, -2, w, 6, 4, 0.23F),
                px, py, jx, jy);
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
            float rx = slim == 1 ? -2 : -3;
            limbs[slim] = new Limb[]{
                    limb(40, 16, 40, 32, rx, w, -5, 2, rx + w / 2F, 4, -w / 2F, -2),
                    limb(32, 48, 48, 48, -1, w, 5, 2, -1 + w / 2F, 4, -w / 2F, -2),
                    limb(0, 16, 0, 32, -2, 4, -1.9F, 12, 0, 6, -2, 0),
                    limb(16, 48, 0, 48, -2, 4, 1.9F, 12, 0, 6, -2, 0)};
        }
    }

    public static int index(int part) {
        return part == Parts.RIGHT_ARM ? 0 : part == Parts.LEFT_ARM ? 1 : part == Parts.RIGHT_LEG ? 2 : 3;
    }

    public enum Bone {
        TORSO, HEAD, RIGHT_UPPER_ARM, RIGHT_FOREARM, LEFT_UPPER_ARM, LEFT_FOREARM,
        RIGHT_THIGH, RIGHT_SHIN, LEFT_THIGH, LEFT_SHIN;

        Bone lower() {
            return values()[ordinal() + 1];
        }
    }

    /** Draws one part pointing from {@code a} to {@code b}. */
    public static void bone(PoseStack stack, Skin skin, Bone bone, Vec3 a, Vec3 b, Vec3 side, float length) {
        build();
        if (length <= 0.02F) {
            stumpAt(stack, skin, a, b);
            return;
        }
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
        if (length < 0.999F) stack.scale(0.45F + 0.55F * length, length, 0.45F + 0.55F * length);
        float pink = Math.max(0, 1 - length);
        if (bone == Bone.TORSO) {
            skin.draw(stack, torso, 0);
            skin.draw(stack, jacket, 0);
        } else if (bone == Bone.HEAD) {
            skin.draw(stack, head, pink);
            skin.draw(stack, hat, pink);
        } else {
            int k = bone.ordinal() - Bone.RIGHT_UPPER_ARM.ordinal(); // pairs: arms, then legs
            Limb l = limbs[skin.slim ? 1 : 0][k / 2];
            boolean lower = k % 2 == 1;
            float cx = k / 2 < 2 && !lower ? l.jx() : 0; // only upper arms are modelled off-centre
            stack.translate(-cx / 16F, k / 2 < 2 && !lower ? 2 / 16F : 0, 0);
            if (lower) {
                skin.draw(stack, l.lower(), pink);
                skin.draw(stack, l.lowerLayer(), pink);
            } else {
                skin.draw(stack, l.upper(), pink);
                skin.draw(stack, l.upperLayer(), pink);
            }
        }
        stack.popPose();
    }

    public static void stumpAt(PoseStack stack, Skin skin, Vec3 a, Vec3 b) {
        VertexConsumer out = skin.buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        cube(stack, out, (float) a.x, (float) a.y, (float) a.z, 0.09F, 0.09F, 0.09F, 0x8E1218, skin.light);
    }

    /** Moves the stack from the entity's feet into model space (units of pixels/16, y down). */
    public static void toModel(PoseStack stack, Pose p, float yaw) {
        stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        stack.translate(0, p.hip, 0);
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
        /** colour multiplier, for charring and frost */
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

        private void draw(PoseStack stack, ModelPart part, float pink) {
            part.render(stack, out(), light, OverlayTexture.NO_OVERLAY,
                    r, g * (1 - pink * 0.45F), b * (1 - pink * 0.45F), 1);
        }
    }

    /**
     * @param growth length of each part 0..1, indexed head, rightArm, leftArm, rightLeg, leftLeg
     */
    public static void draw(PoseStack stack, Skin skin, Pose p, float yaw, float[] growth) {
        draw(stack, skin, p, yaw, growth, null);
    }

    /** {@code onHead} draws things stuck in the head, in head space (pixels/16, y down, front is -z). */
    public static void draw(PoseStack stack, Skin skin, Pose p, float yaw, float[] growth,
                            Consumer<PoseStack> onHead) {
        build();
        stack.pushPose();
        toModel(stack, p, yaw);

        stack.pushPose();
        upperBody(stack, p);
        skin.draw(stack, torso, 0);
        skin.draw(stack, jacket, 0);
        stack.pushPose();
        stack.mulPose(Axis.YP.rotation(p.headTurn));
        stack.mulPose(Axis.XP.rotation(p.head));
        if (growth[0] >= 0.999F) {
            skin.draw(stack, head, 0);
            skin.draw(stack, hat, 0);
        } else {
            stump(stack, skin, 0, 0, 0, 6);
            if (growth[0] > 0.02F) {
                stack.scale(growth[0], growth[0], growth[0]);
                skin.draw(stack, head, 1 - growth[0]);
            }
        }
        if (onHead != null) onHead.accept(stack);
        stack.popPose();
        limbPair(stack, skin, p.rax, p.raz, p.rel, 0, 0, growth[1]);
        limbPair(stack, skin, p.lax, p.laz, p.lel, 0, 1, growth[2]);
        stack.popPose();

        limbPair(stack, skin, p.rlx, p.rlz, p.rkn, p.rks, 2, growth[3]);
        limbPair(stack, skin, p.llx, p.llz, p.lkn, p.lks, 3, growth[4]);
        stack.popPose();
    }

    private static void limbPair(PoseStack stack, Skin skin, float x, float z, float bend, float side,
                                 int index, float growth) {
        Limb l = limbs[skin.slim ? 1 : 0][index];
        stack.pushPose();
        joint(stack, l.px(), l.py(), x, z);
        if (growth < 0.999F) {
            stump(stack, skin, 0, index < 2 ? -1 : 0, 0, 4);
            if (growth <= 0.02F) {
                stack.popPose();
                return;
            }
            float width = 0.45F + 0.55F * growth;
            stack.scale(width, growth, width);
        }
        float pink = Math.max(0, 1 - growth);
        skin.draw(stack, l.upper(), pink);
        skin.draw(stack, l.upperLayer(), pink);
        joint(stack, l.jx(), l.jy(), bend, side);
        skin.draw(stack, l.lower(), pink);
        skin.draw(stack, l.lowerLayer(), pink);
        stack.popPose();
    }

    /** A whole limb (or head) on its own, for pieces that have come off. Drawn about its middle. */
    public static void drawPiece(PoseStack stack, Skin skin, int part) {
        build();
        stack.pushPose();
        stack.scale(-SCALE, -SCALE, SCALE);
        if (part == Parts.HEAD) {
            stack.translate(0, 4 / 16F, 0);
            skin.draw(stack, head, 0);
            skin.draw(stack, hat, 0);
        } else {
            Limb l = limbs[skin.slim ? 1 : 0][index(part)];
            stack.translate(0, (index(part) < 2 ? -4 : -6) / 16F, 0);
            stump(stack, skin, 0, index(part) < 2 ? -1 : 0, 0, 4);
            skin.draw(stack, l.upper(), 0);
            skin.draw(stack, l.upperLayer(), 0);
            joint(stack, l.jx(), l.jy(), 0.25F, 0);
            skin.draw(stack, l.lower(), 0);
            skin.draw(stack, l.lowerLayer(), 0);
        }
        stack.popPose();
    }

    /** Blocky cross-section: red square with a pale centre. Units are model pixels. */
    private static void stump(PoseStack stack, Skin skin, float x, float y, float z, int size) {
        VertexConsumer out = skin.buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        cube(stack, out, x / 16F, y / 16F, z / 16F, size / 32F, 0.6F / 16F, size / 32F, 0x8E1218, skin.light);
        cube(stack, out, x / 16F, y / 16F, z / 16F, size / 90F, 0.8F / 16F, size / 90F, 0xF1E3CB, skin.light);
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

    /**
     * The stretchy pull: strings of voxels from the stump to the part that sag, thin out, snap one
     * by one and then recoil into both ends.
     *
     * @param pull       0..1 how far the part has been drawn away
     * @param sinceBreak ticks since the part came off, or negative while still attached
     */
    public static void strands(PoseStack stack, MultiBufferSource buffers, float[] from, float[] to, float pull,
                               float sinceBreak, int color, int light, int seed) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        for (int k = 0; k < 9; k++) {
            float ox = (hash(seed + k * 3) - 0.5F) * 0.2F;
            float oy = (hash(seed + k * 3 + 1) - 0.5F) * 0.12F;
            float oz = (hash(seed + k * 3 + 2) - 0.5F) * 0.2F;
            boolean snapped = sinceBreak >= 0 || pull > 0.6F + 0.4F * hash(seed + k + 40);
            float recoil = sinceBreak >= 0 ? Math.max(0, 1 - sinceBreak / 14F) : 0.45F;
            if (sinceBreak >= 14) continue;
            float sag = (0.08F + 0.22F * hash(seed + k + 80)) * pull;
            int steps = 16;
            for (int i = 0; i <= steps; i++) {
                float u = i / (float) steps;
                if (snapped && u > recoil * 0.5F && u < 1 - recoil * 0.5F) continue;
                float droop = snapped ? (u < 0.5F ? u : 1 - u) * sag * 2.5F : Mth.sin(u * Mth.PI) * sag;
                float thin = 1 - 0.75F * Mth.sin(u * Mth.PI) * pull;
                float size = (k < 3 ? 0.04F : 0.024F) * thin;
                int tone = (i + k) % 4 == 0 ? 0xF0A0A0 : color;
                cube(stack, out, Mth.lerp(u, from[0], to[0]) + ox, Mth.lerp(u, from[1], to[1]) + oy - droop,
                        Mth.lerp(u, from[2], to[2]) + oz, size, size, size, tone, light);
            }
        }
    }
}
