package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.*;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A hunched brute, in the mood of a mutant zombie: a huge humped back, the head low and forward, long
 * arms ending in great fists and short legs. It is cut from the ordinary skin layout, so the skin wraps on.
 */
final class HulkModel {
    /** A skin box and its outer layer. */
    record Piece(ModelPart base, ModelPart over) {}

    private static Piece seat, chest, hump, belly, head, rightShoulder, rightUpper, rightLower, rightFist, leftShoulder,
            leftUpper, leftLower, leftFist, rightThigh, rightShin, leftThigh, leftShin;
    private static final float HUNCH = 0.38f, HIPS = 14;

    static ModelPart box(int u, int v, float x, float y, float z, float w, float h, float d, float grow) {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("box", CubeListBuilder.create().texOffs(u, v)
                .addBox(x, y, z, w, h, d, new CubeDeformation(grow)), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64).bakeRoot().getChild("box");
    }

    static Piece piece(int u, int v, int ou, int ov, float y, float w, float h, float d) {
        return new Piece(box(u, v, -w / 2, y, -d / 2, w, h, d, 0), box(ou, ov, -w / 2, y, -d / 2, w, h, d, 0.25f));
    }

    private static void build() {
        ModelPart under = box(16, 16, -4, 0, -2, 8, 1, 4, 0); // its underside is the dark of the shorts
        seat = new Piece(under, under);
        chest = piece(16, 16, 16, 32, 0, 8, 7, 4);
        hump = piece(16, 16, 16, 32, 0, 8, 3, 4);
        belly = piece(16, 23, 16, 39, 0, 8, 5, 4);
        head = piece(0, 0, 32, 0, -8, 8, 8, 8);
        rightShoulder = piece(40, 16, 40, 32, -2, 4, 4, 4);
        rightUpper = piece(40, 16, 40, 32, -2, 4, 6, 4);
        rightLower = piece(40, 22, 40, 38, 0, 4, 6, 4);
        rightFist = piece(40, 26, 40, 42, 0, 4, 2, 4);
        leftShoulder = piece(32, 48, 48, 48, -2, 4, 4, 4);
        leftUpper = piece(32, 48, 48, 48, -2, 4, 6, 4);
        leftLower = piece(32, 54, 48, 54, 0, 4, 6, 4);
        leftFist = piece(32, 58, 48, 58, 0, 4, 2, 4);
        rightThigh = piece(0, 16, 0, 32, 0, 4, 6, 4);
        rightShin = piece(0, 22, 0, 38, 0, 4, 6, 4);
        leftThigh = piece(16, 48, 0, 48, 0, 4, 6, 4);
        leftShin = piece(16, 54, 0, 54, 0, 4, 6, 4);
    }

    /** Drawn in the player model's space, moving with whatever pose the ordinary parts are in. */
    static void render(PoseStack pose, MultiBufferSource buffers, int light, ResourceLocation texture,
                       PlayerModel<AbstractClientPlayer> posed, float scale, AbstractClientPlayer player) {
        if (chest == null) build();
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        pose.pushPose();
        pose.translate(0, 1.5, 0); // grow from the feet
        pose.scale(scale, scale, scale);
        pose.translate(0, -1.5, 0);

        float lean = HUNCH + posed.body.xRot;
        joint(pose, 0, HIPS, 1, lean, posed.body.yRot, posed.body.zRot);
        draw(pose, out, light, belly, 0, -5.5f, 0, 1.35f, 1.2f, 1.4f);
        draw(pose, out, light, seat, 0, 0.7f, 0, 1.45f, 0.2f, 1.55f); // closes the belly from below
        draw(pose, out, light, chest, 0, -13.6f, 0, 2.05f, 1.25f, 2.0f);
        draw(pose, out, light, hump, 0, -16.4f, 1.6f, 1.65f, 1.2f, 1.8f);
        pose.popPose();

        ModelPart h = posed.head;
        Vector3f neck = onBack(lean, posed.body.yRot, 0, -13.5f, -3);
        // looking up, the head would sink into the hump: tip it less, and crane it up and forward instead
        float up = Math.max(0, -h.xRot);
        joint(pose, neck.x, neck.y - up * 2.2f, neck.z - up * 3, h.xRot + up * 0.55f, h.yRot, h.zRot);
        draw(pose, out, light, head, 0, 0.5f, -1.2f, 0.95f, 0.9f, 0.95f);
        pose.popPose();

        ModelPart[] arms = {posed.rightArm, posed.leftArm};
        Piece[][] armPieces = {{rightShoulder, rightUpper, rightLower, rightFist},
                {leftShoulder, leftUpper, leftLower, leftFist}};
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            Vector3f shoulder = onBack(lean, posed.body.yRot, side * 10.5f, -11.5f, 0);
            joint(pose, shoulder.x, shoulder.y, shoulder.z, arms[i].xRot, arms[i].yRot, arms[i].zRot - side * 0.1f);
            draw(pose, out, light, armPieces[i][0], side * 0.6f, -0.3f, 0, 2.3f, 1.3f, 2.3f);
            draw(pose, out, light, armPieces[i][1], 0, 0, 0, 1.8f, 1.35f, 1.8f);
            draw(pose, out, light, armPieces[i][2], side * 0.4f, 5.2f, 0, 2.3f, 1.35f, 2.3f);
            draw(pose, out, light, armPieces[i][3], side * 0.4f, 12.8f, 0, 2.55f, 2.2f, 2.55f);
            if (hold(pose, buffers, light, player, i == 0, side * 0.4f, 15.0f, 5.1f)) {
                out = buffers.getBuffer(RenderType.entityTranslucent(texture)); // the item used another buffer
            }
            pose.popPose();
        }

        ModelPart[] legs = {posed.rightLeg, posed.leftLeg};
        Piece[][] legPieces = {{rightThigh, rightShin}, {leftThigh, leftShin}};
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            joint(pose, side * 4, HIPS, 1, legs[i].xRot, legs[i].yRot, legs[i].zRot - side * 0.06f);
            draw(pose, out, light, legPieces[i][0], 0, 0, 0, 1.75f, 0.85f, 1.75f);
            draw(pose, out, light, legPieces[i][1], 0, 5, -0.3f, 1.55f, 0.83f, 1.65f);
            pose.popPose();
        }
        pose.popPose();
    }

    /**
     * Puts what is in this hand into the fist, at (x, y) in the arm's space. A handle goes through the
     * middle of the fist; a block or anything else small would vanish inside, so it sits at its front.
     */
    static boolean hold(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                        boolean right, float x, float y, float front) {
        boolean main = right == (player.getMainArm() == HumanoidArm.RIGHT);
        ItemStack stack = ClientEvents.held(player)[main ? 0 : 1];
        if (stack.isEmpty()) return false;
        Item item = stack.getItem();
        boolean handle = item instanceof TieredItem || item instanceof TridentItem || item instanceof ProjectileWeaponItem
                || item instanceof FishingRodItem || item instanceof SyringeItem;
        boolean block = item instanceof BlockItem;
        pose.pushPose();
        pose.translate(x / 16, y / 16, (handle ? 0 : -front) / 16);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        float size = handle ? 1.15f : block ? 1.5f : 1.3f;
        pose.scale(size, size, size);
        if (block) pose.translate(0, -2.5 / 16, 0); // block models sit a little above the grip
        Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(player, stack,
                right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                !right, pose, buffers, light);
        pose.popPose();
        return true;
    }

    /** Where a spot on the hunched back ends up. */
    private static Vector3f onBack(float lean, float turn, float x, float y, float z) {
        return new Quaternionf().rotationZYX(0, turn, lean).transform(new Vector3f(x, y, z)).add(0, HIPS, 1);
    }

    static void joint(PoseStack pose, float x, float y, float z, float xRot, float yRot, float zRot) {
        pose.pushPose();
        pose.translate(x / 16, y / 16, z / 16);
        pose.mulPose(new Quaternionf().rotationZYX(zRot, yRot, xRot));
    }

    static void draw(PoseStack pose, VertexConsumer out, int light, Piece piece,
                             float x, float y, float z, float sx, float sy, float sz) {
        pose.pushPose();
        pose.translate(x / 16, y / 16, z / 16);
        pose.scale(sx, sy, sz);
        piece.base().render(pose, out, light, OverlayTexture.NO_OVERLAY);
        piece.over().render(pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
