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
    private static final ResourceLocation OPEN_HELMET =
            new ResourceLocation(CraftwarsMod.ID, "textures/entity/ironman_open.png");
    private static final ResourceLocation FIRELIGHT =
            new ResourceLocation(CraftwarsMod.ID, "textures/entity/ironman_glow.png");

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
        if (!PoseLayer.posed(base)) pose(model, player, partialTick, age); // otherwise it was copied posed

        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);

        boolean suit = Power.suited(player);
        ResourceLocation skin = player.getSkinTextureLocation();
        ClientData.Act now = ClientData.act(player);
        float since = now == null ? 0 : ClientData.ticks - now.start() + partialTick;
        if (suit && Power.isGroot(player)) {
            GrootModel.render(pose, buffers, light, Skins.suit(player), model, fit(pose, 0.75f), player);
            return;
        }
        if (Power.isHulk(player)) {
            if (suit) { // swelling up as he turns
                float grown = now != null && now.type() == Hulk.ANIM_UP ? Mth.clamp(since / 30, 0, 1) : 1;
                float scale = 1 + (Hulk.SCALE - 1) * grown * grown * (3 - 2 * grown);
                if (grown < 1) scale += Mth.sin(since * 2.4f) * 0.04f;
                HulkModel.render(pose, buffers, light, Skins.suit(player), model, scale * fit(pose, 0.55f), player);
                return;
            }
            if (now != null && now.type() == Hulk.ANIM_DOWN && since < now.length()) { // shrinking back
                float scale = Hulk.SCALE - (Hulk.SCALE - 1) * Mth.clamp(since / now.length(), 0, 1);
                HulkModel.render(pose, buffers, light, Skins.suit(player), model, scale * fit(pose, 0.55f), player);
                return;
            }
        }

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
        draw(model, pose, buffers, light, suit ? Skins.suit(player) : skin);

        model.setAllVisible(false);
        model.head.visible = true;
        boolean mask = Power.masked(player);
        model.hat.visible = mask || player.isModelPartShown(PlayerModelPart.HAT);
        boolean open = Power.isIron(player) && suit && !mask;
        if (suit && Power.isStrange(player)) {
            // his suit has no head of its own: your face stays, with the collar over it
            draw(model, pose, buffers, light, skin);
            pose.pushPose();
            float x = model.head.x / 16f, y = model.head.y / 16f, z = model.head.z / 16f;
            pose.translate(x, y, z);
            pose.scale(1.05f, 1.05f, 1.05f);
            pose.translate(-x, -y, -z);
            model.head.visible = false;
            model.hat.visible = true;
            draw(model, pose, buffers, light, Skins.suit(player));
            pose.popPose();
        } else if (pieces == null || pieces[5] < 1) {
            if (open) model.hat.visible = false; // your own face, without your hat poking through
            draw(model, pose, buffers, light, mask ? Power.hero(player).suit : skin);
        }
        if (open) { // the helmet with its faceplate up, a touch bigger than your head
            pose.pushPose();
            float x = model.head.x / 16f, y = model.head.y / 16f, z = model.head.z / 16f;
            pose.translate(x, y, z);
            pose.scale(1.05f, 1.05f, 1.05f);
            pose.translate(-x, -y, -z);
            model.hat.visible = true;
            draw(model, pose, buffers, light, OPEN_HELMET);
            pose.popPose();
        }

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

    /** Where each piece sets off from: x to its side, y up (negative), z behind (positive) or in front. */
    private static final float[][] FROM = {
            {-3f, -1f, 3.5f}, {3f, -1.6f, 3f}, {-1.6f, 0f, 4.5f},
            {1.6f, -0.4f, 5f}, {0f, -1.4f, -4.5f}, {0f, -3.2f, 2.5f}};
    /** The middle of each piece and its bottom end, measured from the joint it turns on. */
    private static final float[] MIDDLE = {4, 4, 6, 6, 6, -4}, BOTTOM = {10, 10, 12, 12, 12, 0};

    /**
     * Armour in the air, as in the films: each piece rockets in on a curve, top first with its thruster
     * behind it, swings upright as it brakes, and clamps on with a flash.
     */
    private void pieces(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers, int light,
                        AbstractClientPlayer player, float[] progress, float age) {
        ClientData.Act act = ClientData.act(player);
        boolean coming = act.type() == Abilities.ANIM_SUIT_UP;
        float since = ClientData.ticks - act.start() + (age - (int) age);
        for (int i = 0; i < 6; i++) {
            float p = progress[i];
            if (p <= 0) continue;
            ModelPart[] parts = parts(model, i);
            Vec3 from = new Vec3(FROM[i][0], FROM[i][1], FROM[i][2]);
            Vec3 turn = new Vec3(from.x * 0.45, -0.1, from.z * 0.2); // the curve bends in close to you
            double s = 1 - (1 - p) * (1 - p);
            Vec3 at = from.scale((1 - s) * (1 - s)).add(turn.scale(2 * (1 - s) * s));
            Vec3 heading = turn.subtract(from).scale(1 - s).add(turn.scale(-s));
            float upright = Mth.clamp((p - 0.45f) / 0.45f, 0, 1);
            upright = upright * upright * (3 - 2 * upright);

            float cx = parts[0].x / 16f, cy = (parts[0].y + MIDDLE[i]) / 16f, cz = parts[0].z / 16f;
            pose.pushPose();
            pose.translate(at.x, at.y, at.z);
            pose.translate(cx, cy, cz);
            if (heading.lengthSqr() > 1.0E-4 && upright < 1) {
                var aim = new org.joml.Quaternionf().rotationTo(new org.joml.Vector3f(0, -1, 0),
                        heading.normalize().toVector3f());
                pose.mulPose(aim.slerp(new org.joml.Quaternionf(), upright));
            }
            pose.translate(-cx, -cy, -cz);
            model.setAllVisible(false);
            parts[0].visible = parts[1].visible = true;
            draw(model, pose, buffers, light, Power.hero(player).suit);
            if (p < 0.98f) {
                pose.pushPose();
                parts[0].translateAndRotate(pose);
                Quads.fire(pose, buffers, new Vec3(0, BOTTOM[i] / 16f, 0), new Vec3(0, 1, 0),
                        0.25 + (1 - p) * 0.9, i == 4 ? 0.22 : 0.15, age + i * 3);
                pose.popPose();
            }
            pose.popPose();

            float locked = since - IronMan.ARRIVE[i];
            if (coming && p >= 1 && locked >= 0 && locked < 5) { // the flash as it clamps
                Quads.halo(pose, buffers, new Vec3(cx, cy, cz - 0.15), 0.9 * (1 - locked / 5));
            }
        }
    }

    /** Blue fire under both palms and both boots, and its light on the armour next to it. */
    private static void thrusters(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers,
                                  AbstractClientPlayer player, float partial, float age) {
        float fast = IronClient.fast(player, partial);
        model.setAllVisible(false);
        model.rightArm.visible = model.leftArm.visible = model.rightLeg.visible = model.leftLeg.visible = true;
        model.rightSleeve.visible = model.leftSleeve.visible = model.rightPants.visible = model.leftPants.visible = true;
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucentEmissive(FIRELIGHT)),
                Quads.FULL, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);

        ModelPart[] limbs = {model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
        double[] x = {-0.0625, 0.0625, 0, 0}, y = {0.62, 0.62, 0.74, 0.74};
        for (int i = 0; i < 4; i++) {
            boolean hand = i < 2;
            double length = hand ? 0.6 + fast * 0.3 : 0.9 + fast * 0.75;
            pose.pushPose();
            limbs[i].translateAndRotate(pose);
            Quads.fire(pose, buffers, new Vec3(x[i], y[i], 0), new Vec3(0, 1, 0), length, hand ? 0.17 : 0.23,
                    age + i * 2.3f);
            pose.popPose();
        }
    }

    private static void draw(PlayerModel<AbstractClientPlayer> model, PoseStack pose, MultiBufferSource buffers,
                             int light, ResourceLocation texture) {
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        model.renderToBuffer(pose, out, light, OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
    }

    static void pose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player,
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
        } else if (Power.isHulk(player)) {
            if (act != null && ClientData.ticks - act.start() + partialTick < act.length()) {
                hulkPose(model, act, ClientData.ticks - act.start() + partialTick);
            }
        } else if (Power.isGroot(player)) {
            if (act != null && ClientData.ticks - act.start() + partialTick < act.length()) {
                grootPose(model, act, ClientData.ticks - act.start() + partialTick);
            }
        } else if (Power.isStrange(player)) {
            if (act != null) strangePose(model, act, ClientData.ticks - act.start() + partialTick);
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

    private static void grootPose(PlayerModel<AbstractClientPlayer> model, ClientData.Act act, float t) {
        float k = IronClient.window(t, 0, 4, act.length() - 4, act.length());
        if (act.type() == Groot.ANIM_VINE) { // the arm thrown straight out
            arm(model.rightArm, k, -Mth.HALF_PI + model.head.xRot, model.head.yRot, 0);
        } else if (act.type() == Groot.ANIM_BARK) { // arms spread wide, then around
            float round = Mth.clamp((t - 8) / 10, 0, 1);
            arm(model.rightArm, k, -1.4f * round - 0.2f, 0, 1.6f - 1.9f * round);
            arm(model.leftArm, k, -1.4f * round - 0.2f, 0, -1.6f + 1.9f * round);
        } else if (act.type() == Groot.ANIM_FLIES) { // hands lifted, looking up
            arm(model.rightArm, k, -1.1f, -0.4f, 0.5f);
            arm(model.leftArm, k, -1.1f, 0.4f, -0.5f);
            model.head.xRot = Mth.lerp(k, model.head.xRot, -0.35f);
        } else if (act.type() == Groot.ANIM_ROOT) { // stooping to drive his fingers into the ground
            arm(model.rightArm, k, -0.9f, 0, 0.15f);
            arm(model.leftArm, k, -0.9f, 0, -0.15f);
            model.body.xRot = 0.55f * k;
        }
    }

    private static void hulkPose(PlayerModel<AbstractClientPlayer> model, ClientData.Act act, float t) {
        float k = IronClient.window(t, 0, 4, act.length() - 4, act.length());
        if (act.type() == Hulk.ANIM_UP) { // fists out, head back, roaring
            float shake = Mth.sin(t * 2.1f) * 0.08f;
            arm(model.rightArm, k, -0.5f + shake, 0, 1.25f);
            arm(model.leftArm, k, -0.5f - shake, 0, -1.25f);
            model.head.xRot = Mth.lerp(k, model.head.xRot, -0.7f);
            model.body.xRot = -0.12f * k;
        } else if (act.type() == Hulk.ANIM_SMASH) { // up over the head, then down hard
            float down = Mth.clamp((t - 6) / 3, 0, 1);
            float aim = Mth.lerp(down, -3.0f, -0.5f);
            arm(model.rightArm, k, aim, 0, 0.1f);
            arm(model.leftArm, k, aim, 0, -0.1f);
            model.body.xRot = (down * 0.45f - (1 - down) * 0.15f) * k;
        } else if (act.type() == Hulk.ANIM_CLAP) { // wide, then together
            float shut = Mth.clamp((t - 5) / 2, 0, 1);
            float open = Mth.lerp(shut, 1.5f, -0.35f);
            arm(model.rightArm, k, -Mth.HALF_PI, open, 0);
            arm(model.leftArm, k, -Mth.HALF_PI, -open, 0);
        } else if (act.type() == Hulk.ANIM_HOLD) {
            arm(model.rightArm, k, -2.9f, 0, -0.1f);
            arm(model.leftArm, k, -2.9f, 0, 0.1f);
        } else if (act.type() == Hulk.ANIM_TOSS) {
            float aim = Mth.lerp(Mth.clamp(t / 4, 0, 1), -2.9f, -0.9f);
            arm(model.rightArm, k, aim, 0, 0);
            arm(model.leftArm, k, aim, 0, 0);
        } else if (act.type() == Hulk.ANIM_LEAP) {
            arm(model.rightArm, k, 0.9f, 0, 0.4f);
            arm(model.leftArm, k, 0.9f, 0, -0.4f);
            arm(model.rightLeg, k, -0.9f, 0, 0.1f);
            arm(model.leftLeg, k, 0.5f, 0, -0.1f);
        }
    }

    /** In the inventory and the H menu the player is drawn many times larger; there he shrinks to fit. */
    private static float fit(PoseStack pose, float small) {
        return pose.last().pose().getScale(new org.joml.Vector3f()).x() > 4 ? small : 1;
    }

    /** Arms for his spells; they ease in and out. */
    private static void strangePose(PlayerModel<AbstractClientPlayer> model, ClientData.Act act, float t) {
        float k = IronClient.window(t, 0, 5, act.length() - 6, act.length());
        float aim = -Mth.HALF_PI + model.head.xRot;
        if (act.type() == Strange.ANIM_BANDS) { // both hands throw
            arm(model.rightArm, k, aim + Mth.sin(t * 0.5f) * 0.15f, model.head.yRot - 0.25f, 0);
            arm(model.leftArm, k, aim - Mth.sin(t * 0.5f) * 0.15f, model.head.yRot + 0.25f, 0);
        } else if (act.type() == Strange.ANIM_SHIELD) {
            arm(model.rightArm, k, aim, -0.35f, 0);
            arm(model.leftArm, k, aim, 0.35f, 0);
        } else if (act.type() == Strange.ANIM_TIME) { // wrists together at the chest, turning the stone
            float turn = Mth.sin(t * 0.3f) * 0.15f;
            arm(model.rightArm, k, -1.25f + turn, -0.55f, 0);
            arm(model.leftArm, k, -1.25f - turn, 0.55f, 0);
        } else if (act.type() == Strange.ANIM_PORTAL) { // one hand held out, the other circles
            arm(model.leftArm, k, aim, 0.15f, 0);
            arm(model.rightArm, k, aim + Mth.sin(t * 0.7f) * 0.4f, Mth.cos(t * 0.7f) * 0.4f - 0.15f, 0);
        }
    }

    private static void arm(ModelPart part, float k, float x, float y, float z) {
        set(part, Mth.lerp(k, part.xRot, x), Mth.lerp(k, part.yRot, y), Mth.lerp(k, part.zRot, z));
    }

    private static void ironPose(PlayerModel<AbstractClientPlayer> model, AbstractClientPlayer player,
                                 ClientData.Act act, float partialTick, float age) {
        float t = act == null ? 0 : ClientData.ticks - act.start() + partialTick;
        int type = act == null ? 0 : act.type();
        float lean = IronClient.leanAngle(player, partialTick);
        // 360 degrees looks like 0, but easing it back to 0 would spin the head right round
        model.head.yRot = (float) Math.IEEEremainder(model.head.yRot, Math.PI * 2);

        if (IronClient.airborne(player)) {
            float fast = IronClient.fast(player, partialTick);
            float bob = Mth.sin(age * 0.11f) * 0.045f;
            // no sneaking or walking shapes in the air: every part back on its joint
            model.head.setPos(0, 0, 0);
            model.body.setPos(0, 0, 0);
            model.rightArm.setPos(-5, 2, 0);
            model.leftArm.setPos(5, 2, 0);
            model.rightLeg.setPos(-1.9f, 12, 0);
            model.leftLeg.setPos(1.9f, 12, 0);
            set(model.body, 0, 0, 0);
            // hovering: palms down and a little out, one leg relaxed. Flying: arms swept along your sides.
            set(model.rightArm, Mth.lerp(fast, -0.2f, 0.22f) + bob, 0, Mth.lerp(fast, 0.45f, 0.1f));
            set(model.leftArm, Mth.lerp(fast, -0.2f, 0.22f) - bob, 0, -Mth.lerp(fast, 0.45f, 0.1f));
            set(model.rightLeg, Mth.lerp(fast, -0.08f, 0.04f) + bob * 0.5f, 0, Mth.lerp(fast, 0.08f, 0.015f));
            set(model.leftLeg, Mth.lerp(fast, 0.16f, 0.04f) - bob * 0.5f, 0, -Mth.lerp(fast, 0.08f, 0.015f));
            model.head.xRot = Mth.clamp(model.head.xRot - lean, -1.45f, 0.9f); // eyes stay ahead
            model.head.zRot = 0;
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
            float k = blastRaise(t);
            float kick = t < IronMan.BLAST_FIRE ? 0 : Math.max(0, 1 - (t - IronMan.BLAST_FIRE) / 5f) * 0.3f;
            float aim = Mth.clamp(-Mth.HALF_PI + model.head.xRot - kick, -3.1f, 0.2f);
            set(arm, Mth.lerp(k, arm.xRot, aim), Mth.lerp(k, arm.yRot, model.head.yRot), Mth.lerp(k, arm.zRot, 0));
        } else if (type == Abilities.ANIM_UNIBEAM) {
            float k = IronClient.window(t, 0, 10, IronMan.BEAM_TO - 4, IronMan.BEAM_TO + 4);
            set(model.rightArm, 0.45f * k, 0, 0.6f * k);
            set(model.leftArm, 0.45f * k, 0, -0.6f * k);
            if (!IronClient.airborne(player)) {
                set(model.rightLeg, -0.3f * k, 0, 0.14f * k);
                set(model.leftLeg, 0.35f * k, 0, -0.14f * k);
            }
        } else if (type == Abilities.ANIM_LASERS) {
            float k = IronClient.window(t, 0, IronMan.CUT_FROM, IronMan.CUT_TO, IronMan.CUT_LENGTH);
            set(model.rightArm, 0, 0, Mth.HALF_PI * k);
            set(model.leftArm, 0, 0, -Mth.HALF_PI * k);
            set(model.rightLeg, 0, 0, 0.12f * k);
            set(model.leftLeg, 0, 0, -0.12f * k);
        } else if (type == Abilities.ANIM_LAND) { // slam down on one knee and a fist, look up, rise
            float k = IronClient.window(t, 0, 3, 23, 35);
            float punch = IronClient.window(t, 0, 3, 5, 9);
            set(model.body, 0.5f * k, 0.1f * k, 0);
            model.body.setPos(0, 3.2f * k, 0);
            model.head.setPos(0, 4.2f * k, -0.5f * k);
            model.rightArm.setPos(-5, 2 + 3.4f * k, -0.5f * k);
            model.leftArm.setPos(5, 2 + 3.0f * k, 0);
            set(model.rightArm, (-0.55f - 0.25f * punch) * k, 0, -0.12f * k);
            set(model.leftArm, 0.75f * k, 0, -1.0f * k);
            model.rightLeg.setPos(-1.9f, 12, 1.5f * k);
            model.leftLeg.setPos(1.9f, 12, 4.5f * k);
            set(model.rightLeg, -1.4f * k, 0.2f * k, 0.08f * k);
            set(model.leftLeg, 0.95f * k, 0, -0.1f * k);
            float look = IronClient.window(t, 14, 20, 26, 33);
            model.head.xRot = Mth.lerp(look, 0.65f * k, -0.2f);
            model.head.yRot *= 1 - k;
        }
    }

    /** 0 at rest, 1 with the palm held out: up, hold while the bolt leaves, back down. */
    static float blastRaise(float t) {
        return IronClient.window(t, 0, IronMan.BLAST_FIRE, 11, IronMan.BLAST_LENGTH);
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
