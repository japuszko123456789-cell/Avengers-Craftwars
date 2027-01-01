package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import static com.avengers.craftwars.HulkModel.*;

/**
 * A tall, long-limbed shape: long legs, a broad chest over a narrow middle and long arms. It is cut
 * from the ordinary skin layout, so the skin wraps on; the skin's outer layer stands proud of it.
 */
final class GrootModel {
    private static Piece chest, belly, head, rightUpper, rightLower, rightHand, leftUpper, leftLower, leftHand,
            rightThigh, rightShin, leftThigh, leftShin;
    private static final float HIPS = 6.6f, TORSO = 13.6f;

    private static Piece deep(int u, int v, int ou, int ov, float y, float w, float h, float d) {
        return new Piece(box(u, v, -w / 2, y, -d / 2, w, h, d, 0), box(ou, ov, -w / 2, y, -d / 2, w, h, d, 0.45f));
    }

    private static void build() {
        chest = deep(16, 16, 16, 32, 0, 8, 7, 4);
        belly = deep(16, 23, 16, 39, 0, 8, 5, 4);
        head = deep(0, 0, 32, 0, -8, 8, 8, 8);
        rightUpper = deep(40, 16, 40, 32, -2, 4, 6, 4);
        rightLower = deep(40, 22, 40, 38, 0, 4, 6, 4);
        rightHand = deep(40, 26, 40, 42, 0, 4, 2, 4);
        leftUpper = deep(32, 48, 48, 48, -2, 4, 6, 4);
        leftLower = deep(32, 54, 48, 54, 0, 4, 6, 4);
        leftHand = deep(32, 58, 48, 58, 0, 4, 2, 4);
        rightThigh = deep(0, 16, 0, 32, 0, 4, 6, 4);
        rightShin = deep(0, 22, 0, 38, 0, 4, 6, 4);
        leftThigh = deep(16, 48, 0, 48, 0, 4, 6, 4);
        leftShin = deep(16, 54, 0, 54, 0, 4, 6, 4);
    }

    static void render(PoseStack pose, MultiBufferSource buffers, int light, ResourceLocation texture,
                       PlayerModel<AbstractClientPlayer> posed, float scale, AbstractClientPlayer player) {
        if (chest == null) build();
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        pose.pushPose();
        pose.translate(0, 1.5, 0); // grow from the feet
        pose.scale(scale, scale, scale);
        pose.translate(0, -1.5, 0);

        float bend = posed.body.xRot;
        joint(pose, 0, HIPS, 0, bend, posed.body.yRot, posed.body.zRot);
        draw(pose, out, light, belly, 0, -5.8f, 0, 0.9f, 1.18f, 1.0f);
        draw(pose, out, light, chest, 0, -TORSO, 0, 1.3f, 1.14f, 1.3f);
        pose.popPose();

        ModelPart h = posed.head;
        float neckY = HIPS - TORSO * net.minecraft.util.Mth.cos(bend), neckZ = -TORSO * net.minecraft.util.Mth.sin(bend);
        joint(pose, 0, neckY, neckZ, h.xRot, h.yRot, h.zRot);
        draw(pose, out, light, head, 0, 0.3f, 0, 0.95f, 1.05f, 0.95f);
        pose.popPose();

        ModelPart[] arms = {posed.rightArm, posed.leftArm};
        Piece[][] armPieces = {{rightUpper, rightLower, rightHand}, {leftUpper, leftLower, leftHand}};
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            joint(pose, side * 7f, neckY + 1.5f, neckZ, arms[i].xRot, arms[i].yRot, arms[i].zRot - side * 0.07f);
            draw(pose, out, light, armPieces[i][0], 0, 0, 0, 0.95f, 1.35f, 0.95f);
            draw(pose, out, light, armPieces[i][1], side * 0.2f, 5.2f, 0, 1.12f, 1.45f, 1.12f);
            draw(pose, out, light, armPieces[i][2], side * 0.2f, 13.8f, 0, 1.25f, 1.9f, 1.25f);
            if (hold(pose, buffers, light, player, i == 0, side * 0.2f, 15.8f, 2.8f)) {
                out = buffers.getBuffer(RenderType.entityTranslucent(texture)); // the item used another buffer
            }
            pose.popPose();
        }

        ModelPart[] legs = {posed.rightLeg, posed.leftLeg};
        Piece[][] legPieces = {{rightThigh, rightShin}, {leftThigh, leftShin}};
        for (int i = 0; i < 2; i++) {
            int side = i == 0 ? -1 : 1;
            joint(pose, side * 2.4f, HIPS, 0, legs[i].xRot, legs[i].yRot, legs[i].zRot);
            draw(pose, out, light, legPieces[i][0], 0, 0, 0, 0.95f, 1.45f, 0.95f);
            draw(pose, out, light, legPieces[i][1], 0, 8.7f, 0, 1.12f, 1.45f, 1.18f);
            pose.popPose();
        }
        pose.popPose();
    }
}
