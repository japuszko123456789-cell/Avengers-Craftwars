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

        float[] pieces = Power.isIron(player) ? IronClient.pieces(player, partialTick) : null;
        model.setAllVisible(true);
        model.head.visible = model.hat.visible = false;
        if (!suit) {
            model.jacket.visible = player.isModelPartShown(PlayerModelPart.JACKET);
            model.rightSleeve.visible = player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
            model.leftSleeve.visible = player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
            model.rightPants.visible = player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
            model.leftPants.visible = player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        }
        if (pieces != null) { // your own skin shows until a piece has locked on
            for (int i = 0; i < 5; i++) if (pieces[i] >= 1) hide(model, i);
        }
        draw(model, pose, buffers, light, suit ? Power.hero(player).suit : skin);

        model.setAllVisible(false);
        model.head.visible = true;
        boolean mask = Power.masked(player);
        model.hat.visible = mask || player.isModelPartShown(PlayerModelPart.HAT);
        if (pieces == null || pieces[5] < 1) draw(model, pose, buffers, light, mask ? Power.hero(player).suit : skin);

        if (pieces != null) pieces(model, pose, buffers, light, player, pieces, age);
        if (suit && IronClient.airborne(player)) thrusters(model, pose, buffers, player, partialTick, age);
    }

    private static void hide(PlayerModel<AbstractClientPlayer> model, int piece) {
        parts(model, piece)[0].visible = false;
        parts(model, piece)[1].visible = false;
    }

    private static ModelPart[] parts(PlayerModel<AbstractClientPlayer> m, int piece) {
        return switch (piece) {
            case 0 -> new ModelPart[]{m.rightArm, m.rightSleeve};
            case 1 -> new ModelPart[]{m.leftArm, m.leftSleeve};
            case 2 -> new ModelPart[]{m.rightLeg, m.rightPants};
            case 3 -> new ModelPart[]{m.leftLeg, m.leftPants};
            case 4 -> new ModelPart[]{m.body, m.jacket};
            default -> new ModelPart[]{m.head, m.hat};
        };
    }

    /** Where each piece comes from: x to its side, y up (negative), z from behind or in front. */
    private static final float[][] FROM = {
            {-3.5f, -1.2f, -4f}, {3.5f, -1.6f, -3f}, {-2.5f, -0.4f, 5f},
            {2.5f, -0.8f, 6f}, {0f, -2f, 7f}, {0.5f, -3f, -5f}};

    /** Armour in the air: it swings in on an arc, spinning straight, with its own little thruster. */
    private void pieces(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers, int light,
                        AbstractClientPlayer player, float[] progress, float age) {
        for (int i = 0; i < 6; i++) {
            float p = progress[i];
            if (p <= 0) continue;
            float away = (1 - p) * (1 - p);
            ModelPart[] parts = parts(model, i);
            double ox = FROM[i][0] * away, oy = FROM[i][1] * away - Mth.sin(p * Mth.PI) * 0.45, oz = FROM[i][2] * away;
            pose.pushPose();
            pose.translate(ox, oy, oz);
            float px = parts[0].x / 16f, py = parts[0].y / 16f, pz = parts[0].z / 16f;
            pose.translate(px, py, pz);
            pose.mulPose(new org.joml.Quaternionf().rotationXYZ(away * 4f, away * (i % 2 == 0 ? 5f : -5f), away * 2f));
            pose.translate(-px, -py, -pz);
            model.setAllVisible(false);
            parts[0].visible = parts[1].visible = true;
            draw(model, pose, buffers, light, Power.hero(player).suit);
            if (p < 0.97f) {
                pose.pushPose();
                parts[0].translateAndRotate(pose);
                Quads.flame(pose, Quads.glow(buffers), new Vec3(0, i == 5 ? 0 : 0.68, 0), new Vec3(0, 1, 0),
                        0.3 + away * 0.6 + Mth.sin(age * 2.3f + i) * 0.04, 0.17);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    /** Blue flames under both hands and both boots. */
    private static void thrusters(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers,
                                  AbstractClientPlayer player, float partial, float age) {
        float fast = IronClient.fast(player, partial);
        var glow = Quads.glow(buffers);
        ModelPart[] limbs = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        double[] x = {-0.0625, 0.0625, 0, 0}, y = {0.64, 0.64, 0.76, 0.76};
        for (int i = 0; i < 4; i++) {
            boolean hand = i < 2;
            double length = (hand ? 0.34 + fast * 0.25 : 0.5 + fast * 0.55) + Mth.sin(age * 2.4f + i * 1.7f) * 0.05;
            pose.pushPose();
            limbs[i].translateAndRotate(pose);
            Quads.flame(pose, glow, new Vec3(x[i], y[i], 0), new Vec3(0, 1, 0), length, hand ? 0.17 : 0.23);
            pose.popPose();
        }
    }

    private static void draw(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers,
                             int light, ResourceLocation texture) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        model.renderToBuffer(pose, out, light, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
    }

    private static void pose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player,
                             float partialTick, float age) {
        ClientData.Act act = ClientData.act(player);
        Vec3 anchor = ClientData.SWINGS.get(player.getUUID());
        if (Power.isIron(player)) {
            ironPose(model, player, act, partialTick, age);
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
            if (rise > 0.25f) {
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
            climbPose(model, player, partialTick, age);
        } else if (ClientData.holdsLead(player)) {
            ModelPart main = Hands.mainRight(player) ? model.rightArm : model.leftArm;
            set(main, -0.9f, 0, 0);
        }
    }

    private static void ironPose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player,
                                 ClientData.Act act, float partialTick, float age) {
        float t = act == null ? 0 : ClientData.ticks - act.start() + partialTick;
        int type = act == null ? 0 : act.type();
        float lean = IronClient.leanAngle(player, partialTick);

        if (IronClient.airborne(player)) {
            float fast = IronClient.fast(player, partialTick);
            float bob = Mth.sin(age * 0.15f) * 0.05f;
            float out = Mth.lerp(fast, 0.32f, 0.09f);
            set(model.rightArm, Mth.lerp(fast, -0.05f, 0.18f) + bob, 0, out);
            set(model.leftArm, Mth.lerp(fast, -0.05f, 0.18f) - bob, 0, -out);
            set(model.rightLeg, bob * (1 - fast), 0, Mth.lerp(fast, 0.09f, 0.01f));
            set(model.leftLeg, Mth.lerp(fast, 0.18f, 0) - bob, 0, -Mth.lerp(fast, 0.09f, 0.01f));
            model.head.xRot = Mth.clamp(model.head.xRot - lean, -1.3f, 1f); // eyes stay ahead
        }
        if (type == Abilities.ANIM_SUIT_UP && !Power.suited(player)) {
            float right = IronClient.window(t, 0, 9, 36, 46), left = IronClient.window(t, 20, 28, 54, 62);
            float open = IronClient.window(t, 56, 68, 94, 106);
            float stand = IronClient.window(t, 36, 44, 98, 106);
            set(model.rightArm, -1.55f * right, 0, 0.12f * right + 1.15f * open);
            set(model.leftArm, -1.55f * left, 0, -0.12f * left - 1.15f * open);
            set(model.rightLeg, 0, 0, 0.16f * stand);
            set(model.leftLeg, 0, 0, -0.16f * stand);
            // watch each hand, then lift your chin for the helmet
            model.head.xRot = 0.35f * Math.max(right, left) - 0.3f * IronClient.window(t, 84, 92, 100, 106);
            model.head.yRot = 0.45f * right * (1 - left) - 0.45f * left * IronClient.window(t, 26, 32, 48, 56);
        } else if (type == Abilities.ANIM_BLAST_R || type == Abilities.ANIM_BLAST_L) {
            ModelPart arm = type == Abilities.ANIM_BLAST_R ? model.rightArm : model.leftArm;
            float kick = Math.max(0, 1 - t / 5f) * 0.3f;
            set(arm, Mth.clamp(-Mth.HALF_PI + model.head.xRot - kick, -3.1f, 0.2f), model.head.yRot, 0);
        } else if (type == Abilities.ANIM_UNIBEAM) {
            float k = IronClient.window(t, 0, 10, IronMan.BEAM_TO - 4, IronMan.BEAM_TO + 4);
            set(model.rightArm, 0.45f * k, 0, 0.6f * k);
            set(model.leftArm, 0.45f * k, 0, -0.6f * k);
            if (!IronClient.airborne(player)) {
                set(model.rightLeg, -0.3f * k, 0, 0.14f * k);
                set(model.leftLeg, 0.35f * k, 0, -0.14f * k);
            }
        } else if (type == Abilities.ANIM_LAND) { // one knee and a fist to the floor
            float k = IronClient.window(t, 0, 2, 11, 18);
            set(model.rightArm, -0.75f * k, 0, -0.2f * k);
            set(model.leftArm, 0.5f * k, 0, -0.9f * k);
            set(model.rightLeg, -1.45f * k, 0.15f * k, 0.05f);
            set(model.leftLeg, 0.85f * k, 0, -0.08f);
            model.body.xRot = 0.3f * k;
            model.head.xRot = 0.55f * k;
        }
    }

    /** Spider crawl: opposite hand and knee reach together, the body sways and the head looks ahead. */
    private static void climbPose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player,
                                  float partialTick, float age) {
        float cycle = ClientEvents.climbCycle(player, partialTick);
        double moving = player.getY() - player.yo;
        boolean still = player.position().distanceToSqr(player.xo, player.yo, player.zo) < 0.0004;
        float a = Mth.sin(cycle), b = -a;                          // the two diagonals
        float reachA = Math.max(0, a), reachB = Math.max(0, b);
        float breathe = Mth.sin(age * 0.08f) * 0.04f;

        set(model.rightArm, -2.55f - a * 0.45f + breathe, 0, 0.45f - reachA * 0.25f);
        set(model.leftArm, -2.55f - b * 0.45f - breathe, 0, -0.45f + reachB * 0.25f);
        model.rightArm.y -= a * 2.2f;
        model.leftArm.y -= b * 2.2f;
        set(model.rightLeg, -0.75f - b * 0.55f, 0.55f, 0.5f + reachB * 0.3f);
        set(model.leftLeg, -0.75f - a * 0.55f, -0.55f, -0.5f - reachA * 0.3f);
        model.rightLeg.y -= b * 1.8f;
        model.leftLeg.y -= a * 1.8f;
        model.rightLeg.z -= 1f;
        model.leftLeg.z -= 1f;
        model.body.zRot = a * 0.09f;
        model.body.yRot = a * 0.12f;

        float look = moving > 0.05 ? -1.05f : moving < -0.05 ? 0.75f : -0.45f;
        model.head.xRot = look + breathe;
        model.head.yRot = still ? Mth.sin(age * 0.045f) * 0.7f : 0; // glance around when resting
        model.head.zRot = -a * 0.06f;
    }

    private static void set(ModelPart part, float x, float y, float z) {
        part.xRot = x;
        part.yRot = y;
        part.zRot = z;
    }
}
