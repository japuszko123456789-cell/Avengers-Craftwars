package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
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
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;

/**
 * Draws a powered player (own skin or suit) on the normal six parts and their skin overlays,
 * so every spider pose works with the suit on or off.
 */
public class SuitLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final ResourceLocation TEXTURE =
            new ResourceLocation(CraftwarsMod.ID, "textures/entity/spiderman.png");
    public static PlayerModel<AbstractClientPlayer> wide, slim;

    public SuitLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    /** The suit has wide arms; your own skin may have slim ones. */
    public static PlayerModel<AbstractClientPlayer> modelFor(AbstractClientPlayer player) {
        return !Power.suited(player) && "slim".equals(player.getModelName()) && slim != null ? slim : wide;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float age,
                       float headYaw, float headPitch) {
        if (!Power.has(player) || player.isInvisible() || player.isSpectator()) return;
        PlayerModel<AbstractClientPlayer> base = getParentModel();
        PlayerModel<AbstractClientPlayer> model = modelFor(player);
        model.young = false;
        model.head.copyFrom(base.head);
        model.body.copyFrom(base.body);
        model.rightArm.copyFrom(base.rightArm);
        model.leftArm.copyFrom(base.leftArm);
        model.rightLeg.copyFrom(base.rightLeg);
        model.leftLeg.copyFrom(base.leftLeg);
        pose(model, player, partialTick, age);

        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);

        boolean suit = Power.suited(player);
        ResourceLocation skin = player.getSkinTextureLocation();

        model.setAllVisible(true);
        model.head.visible = model.hat.visible = false;
        if (!suit) {
            model.jacket.visible = player.isModelPartShown(PlayerModelPart.JACKET);
            model.rightSleeve.visible = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
            model.leftSleeve.visible = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
            model.rightPants.visible = player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
            model.leftPants.visible = player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        }
        draw(model, pose, buffers, light, suit ? TEXTURE : skin);

        model.setAllVisible(false);
        model.head.visible = true;
        boolean mask = Power.masked(player);
        model.hat.visible = mask || player.isModelPartShown(PlayerModelPart.HAT);
        draw(model, pose, buffers, light, mask ? TEXTURE : skin);
    }

    private static void draw(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers,
                             int light, ResourceLocation texture) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        model.renderToBuffer(pose, out, light, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
    }

    private static void pose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player,
                             float partialTick, float age) {
        ClientData.Act act = ClientData.act(player);
        ClientData.Emote emote = ClientData.EMOTES.get(player.getUUID());
        Vec3 anchor = ClientData.SWINGS.get(player.getUUID());
        if (emote != null) {
            emotePose(model, emote, age);
        } else if (act != null && act.type() == Abilities.ANIM_ROLL) {
            float k = Mth.sin(Mth.PI * Mth.clamp((ClientData.ticks - act.start() + partialTick) / act.length(), 0, 1));
            set(model.rightArm, -1.4f * k, 0, -0.35f * k);
            set(model.leftArm, -1.4f * k, 0, 0.35f * k);
            set(model.rightLeg, -1.8f * k, 0, 0.1f);
            set(model.leftLeg, -1.8f * k, 0, -0.1f);
            model.head.xRot = 0.8f * k;
        } else if (act != null && act.type() == Abilities.ANIM_DODGE) {
            float k = Mth.sin(Mth.PI * Mth.clamp((ClientData.ticks - act.start() + partialTick) / act.length(), 0, 1));
            set(model.rightArm, -0.4f * k, 0, 1.9f * k);
            set(model.leftArm, -1.6f * k, 0, -0.6f * k);
            set(model.rightLeg, -1.4f * k, 0, 0.5f * k);
            set(model.leftLeg, 0.6f * k, 0, -0.5f * k);
            model.body.zRot = 0.35f * k;
            model.head.zRot = -0.3f * k;
        } else if (anchor != null) {
            Vec3 v = player.position().subtract(player.xo, player.yo, player.zo);
            float speed = (float) Mth.clamp(v.horizontalDistance(), 0, 1.4);
            float rise = (float) Mth.clamp(v.y * 1.5, -1, 1);
            float sway = Mth.sin(age * 0.3f) * 0.12f;
            set(model.rightArm, -Mth.PI, 0, 0);
            if (Motion.onWall(player)) {
                float run = Mth.sin(age * 0.9f);
                set(model.leftArm, run * 0.9f, 0, -0.5f);
                set(model.rightLeg, run * 1.1f, 0, 0.08f);
                set(model.leftLeg, -run * 1.1f, 0, -0.08f);
            } else if (rise > 0.25f) {
                set(model.leftArm, -0.5f, 0, -1.4f);
                set(model.rightLeg, -1.5f * rise + sway, 0, 0.15f);
                set(model.leftLeg, -0.5f * rise - sway, 0, -0.3f);
            } else {
                set(model.leftArm, 0.5f + speed * 0.8f, 0, -0.45f - sway);
                set(model.rightLeg, speed * 0.6f + sway, 0, 0.08f);
                set(model.leftLeg, -0.8f + speed * 0.5f - sway, 0.1f, -0.1f);
            }
            model.head.xRot = Mth.clamp(model.head.xRot - 0.4f, -1, 0.3f);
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
        } else if (ClientData.TETHERS.containsKey(player.getUUID())) {
            set(model.rightArm, -Mth.HALF_PI + model.head.xRot, model.head.yRot, 0);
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

    private static void emotePose(PlayerModel<AbstractClientPlayer> model, ClientData.Emote emote, float age) {
        float breathe = Mth.sin(age * 0.1f) * 0.05f;
        model.head.yRot = 0;
        model.head.zRot = 0;
        if (emote.id() == Emotes.HANG) { // hands on the line, one knee up
            set(model.rightArm, -1.35f + breathe, -0.45f, 0);
            set(model.leftArm, -1.0f - breathe, 0.5f, 0);
            set(model.rightLeg, -1.5f, 0.35f, 0);
            set(model.leftLeg, -0.15f + breathe, 0, -0.05f);
            model.head.xRot = 0.1f;
        } else if (emote.id() == Emotes.LANDING) { // one hand on the ground, one flung back
            set(model.rightArm, -0.6f, 0, -0.1f);
            set(model.leftArm, 0.9f, 0, -1.2f + breathe);
            set(model.rightLeg, -1.5f, 0.35f, 0.1f);
            set(model.leftLeg, 0.9f, 0, -0.5f);
            model.body.xRot = 0.4f;
            model.head.xRot = -0.3f;
            model.head.y += 2;
            model.body.y += 2;
            model.rightArm.y += 2;
            model.leftArm.y += 2;
        } else { // thwip!
            float bounce = Math.max(0, Mth.sin(age * 0.35f));
            set(model.rightArm, -Mth.HALF_PI - bounce * 0.3f, -0.15f, 0);
            set(model.leftArm, -0.4f, 0, -2.3f - bounce * 0.2f);
            set(model.rightLeg, -0.25f, 0, 0.2f);
            set(model.leftLeg, 0.25f, 0, -0.25f);
            model.head.zRot = 0.2f;
        }
    }

    private static void set(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
