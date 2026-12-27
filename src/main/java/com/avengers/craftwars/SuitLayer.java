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
import net.minecraft.world.phys.Vec3;

/**
 * Draws the suit and all spider poses on the normal six parts
 * (head, body, two arms, two legs) and their skin overlays.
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
        if (!Power.suited(player) || player.isInvisible() || player.isSpectator()) return;
        PlayerModel<AbstractClientPlayer> base = getParentModel();
        model.young = false;
        model.head.copyFrom(base.head);
        model.body.copyFrom(base.body);
        model.rightArm.copyFrom(base.rightArm);
        model.leftArm.copyFrom(base.leftArm);
        model.rightLeg.copyFrom(base.rightLeg);
        model.leftLeg.copyFrom(base.leftLeg);
        pose(player, partialTick, age);

        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
        model.setAllVisible(true);
        model.head.visible = model.hat.visible = Power.masked(player);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(TEXTURE)), light,
                OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
    }

    private static void pose(AbstractClientPlayer player, float partialTick, float age) {
        ClientData.Act act = ClientData.act(player);
        Vec3 anchor = ClientData.SWINGS.get(player.getUUID());
        float body = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        if (act != null && act.type() == Abilities.ANIM_ROLL) {
            // Curl into a ball
            float k = Mth.sin(Mth.PI * Mth.clamp((ClientData.ticks - act.start() + partialTick) / act.length(), 0, 1));
            set(model.rightArm, -1.4f * k, 0, -0.35f * k);
            set(model.leftArm, -1.4f * k, 0, 0.35f * k);
            set(model.rightLeg, -1.8f * k, 0, 0.1f);
            set(model.leftLeg, -1.8f * k, 0, -0.1f);
            model.head.xRot = 0.8f * k;
        } else if (act != null && act.type() == Abilities.ANIM_DODGE) {
            // Twist sideways with knees up
            float k = Mth.sin(Mth.PI * Mth.clamp((ClientData.ticks - act.start() + partialTick) / act.length(), 0, 1));
            set(model.rightArm, -0.4f * k, 0, 1.9f * k);
            set(model.leftArm, -1.6f * k, 0, -0.6f * k);
            set(model.rightLeg, -1.4f * k, 0, 0.5f * k);
            set(model.leftLeg, 0.6f * k, 0, -0.5f * k);
            model.body.zRot = 0.35f * k;
            model.head.zRot = -0.3f * k;
        } else if (anchor != null) {
            // The body itself leans along the web, so the right arm goes straight up it
            Vec3 v = player.position().subtract(player.xo, player.yo, player.zo);
            float speed = (float) Mth.clamp(v.horizontalDistance(), 0, 1.4);
            float rise = (float) Mth.clamp(v.y * 1.5, -1, 1);
            float sway = Mth.sin(age * 0.3f) * 0.12f;
            set(model.rightArm, -Mth.PI, 0, 0);
            if (Motion.onWall(player)) { // running along the wall
                float run = Mth.sin(age * 0.9f);
                set(model.leftArm, run * 0.9f, 0, -0.5f);
                set(model.rightLeg, run * 1.1f, 0, 0.08f);
                set(model.leftLeg, -run * 1.1f, 0, -0.08f);
            } else if (rise > 0.25f) { // flying up: tuck the knees
                set(model.leftArm, -0.5f, 0, -1.4f);
                set(model.rightLeg, -1.5f * rise + sway, 0, 0.15f);
                set(model.leftLeg, -0.5f * rise - sway, 0, -0.3f);
            } else { // diving: stretch out, legs trailing
                set(model.leftArm, 0.5f + speed * 0.8f, 0, -0.45f - sway);
                set(model.rightLeg, speed * 0.6f + sway, 0, 0.08f);
                set(model.leftLeg, -0.8f + speed * 0.5f - sway, 0.1f, -0.1f);
            }
            model.head.xRot = Mth.clamp(model.head.xRot - 0.4f, -1, 0.3f);
        } else if (ClientData.TETHERS.containsKey(player.getUUID()) && act == null) {
            set(model.rightArm, -Mth.HALF_PI + model.head.xRot, model.head.yRot, 0);
        } else if (act != null) {
            float t = ClientData.ticks - act.start() + partialTick;
            float aimX = -Mth.HALF_PI + model.head.xRot;
            float aimY = model.head.yRot;
            if (act.type() == Abilities.ANIM_BARRIER) {
                set(model.rightArm, aimX, aimY, 0);
            } else {
                float gap = act.type() == Abilities.ANIM_COCOON ? 4 : 8;
                float kickR = Math.max(0, 1 - (t % gap) / gap * 2.5f);
                float kickL = Math.max(0, 1 - ((t + gap / 2) % gap) / gap * 2.5f);
                set(model.rightArm, aimX - kickR * 0.45f, aimY - 0.1f, kickR * 0.2f);
                set(model.leftArm, aimX - kickL * 0.45f, aimY + 0.1f, -kickL * 0.2f);
                if (act.type() == Abilities.ANIM_COCOON) {
                    set(model.rightLeg, -0.3f, 0, 0.35f);
                    set(model.leftLeg, 0.3f, 0, -0.35f);
                }
            }
        } else if (Power.climbing(player)) {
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
    }

    private static void set(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
