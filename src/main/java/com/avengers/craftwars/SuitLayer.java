package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Draws the player in the Spider-Man skin, using the normal six parts
 * (head, body, two arms, two legs) and their skin overlays. No extra parts.
 */
public class SuitLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ResourceLocation TEXTURE =
            new ResourceLocation(CraftwarsMod.ID, "textures/entity/spiderman.png");
    public static PlayerModel<AbstractClientPlayer> model;

    public SuitLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float age,
                       float headYaw, float headPitch) {
        if (!Power.has(player) || player.isInvisible() || player.isSpectator()) return;
        PlayerModel<AbstractClientPlayer> base = getParentModel();
        model.young = false;
        model.head.copyFrom(base.head);
        model.body.copyFrom(base.body);
        model.rightArm.copyFrom(base.rightArm);
        model.leftArm.copyFrom(base.leftArm);
        model.rightLeg.copyFrom(base.rightLeg);
        model.leftLeg.copyFrom(base.leftLeg);

        if (Power.climbing(player)) {
            climbPose(player, partialTick);
        } else if (ClientEvents.isSwinging(player)) {
            swingPose(age);
        }

        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
        model.setAllVisible(true);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(TEXTURE)), light,
                OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
    }

    /** Spider crawl: opposite arm and leg move together. Freezes when you stop. */
    private static void climbPose(AbstractClientPlayer player, float partialTick) {
        double y = Mth.lerp(partialTick, player.yo, player.getY());
        double x = Mth.lerp(partialTick, player.xo, player.getX());
        double z = Mth.lerp(partialTick, player.zo, player.getZ());
        float step = Mth.sin((float) (y + x + z) * 4f);
        set(model.rightArm, -2.5f + step * 0.55f, 0f, 0.35f);
        set(model.leftArm, -2.5f - step * 0.55f, 0f, -0.35f);
        set(model.rightLeg, -0.5f - step * 0.55f, 0.3f, 0.35f);
        set(model.leftLeg, -0.5f + step * 0.55f, -0.3f, -0.35f);
        model.head.xRot = -0.5f;
        model.head.yRot = 0f;
    }

    private static void swingPose(float age) {
        float sway = Mth.sin(age * 0.25f) * 0.15f;
        set(model.rightArm, -2.9f, 0f, 0.15f);
        set(model.leftArm, 0.6f + sway, 0f, -0.5f);
        set(model.rightLeg, 0.5f + sway, 0f, 0.05f);
        set(model.leftLeg, -0.7f - sway, 0f, -0.05f);
    }

    private static void set(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
