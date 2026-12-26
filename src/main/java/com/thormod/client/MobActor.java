package com.thormod.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.thormod.ThorMod;
import com.thormod.deadpool.Injury;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Animates the attacker during a scene. Body motion transforms the whole mob. For arms, the normal
 * ones are hidden and copies are drawn with our own angles.
 */
@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT)
public final class MobActor {

    /** Arm angles: shoulder x and z for right and left. NaN leaves that arm alone. */
    private record Act(float lean, float rise, float rx, float rz, float lx, float lz) {
    }

    private static Act act(Injury kind, float t) {
        float none = Float.NaN;
        float in = Poses.ease(2, 12, t);
        float pull = Poses.ease(kind.pop * 0.45F, Math.max(1, kind.pop), t);
        float chew = Math.abs(Mth.sin(t * 0.8F));
        return switch (kind) {
            // golem: both hands reach up, clamp, and haul upward and apart
            case HALVED -> new Act(-6 * pull, 0, -1.3F * in - 1.2F * Poses.ease(8, 24, t), -0.25F * pull,
                    -1.3F * in - 1.2F * Poses.ease(8, 24, t), 0.25F * pull);
            // zombie: grips the arm, lunges to bite, then yanks back
            case ZOMBIE_BITE -> new Act(t < kind.pop * 0.6F ? 22 * chew * in : -18 * pull, 0,
                    -1.5F + 0.25F * chew, -0.25F, -1.5F - 0.25F * chew, 0.25F);
            case HEADLESS -> new Act(-4 * pull, 0, -2.0F * in - 0.8F * pull, 0.2F,
                    -2.0F * in - 0.8F * pull, -0.2F);
            // brute: left hand chokes, right hand raises the axe and chops twice
            case BOTH_ARMS -> {
                float swing = -2.8F * Poses.ease(30, kind.pop - 3, t)
                        + 2.5F * Poses.ease(kind.pop - 3, kind.pop, t)
                        - 2.5F * Poses.ease(kind.pop + 6, kind.pop + 15, t)
                        + 2.5F * Poses.ease(kind.pop + 15, kind.pop + 18, t);
                yield new Act(6, 0, swing - 0.3F, 0, -2.0F * in, -0.1F);
            }
            case CHOPPED_ARM, WITHERED_SIDE -> {
                float raise = Poses.ease(10, kind.pop - 5, t);
                float chop = Poses.ease(kind.pop - 3, kind.pop, t);
                yield new Act(-10 * raise + 28 * chop, 0, -3.0F * raise + 2.4F * chop, 0,
                        -1.4F * in, -0.2F);
            }
            // skeleton: takes aim and looses
            case SHOT_LEG -> new Act(0, 0, -1.5F, 0.1F, -1.5F, -0.4F - 0.3F * Poses.ease(kind.pop - 3, kind.pop, t));
            // spider: pounces and thrashes its head
            case VENOM_LEG -> new Act(14 * in + Mth.sin(t * 1.4F) * 8 * in,
                    0.45F * Mth.sin(Mth.PI * Poses.ease(0, 10, t)), none, none, none, none);
            case MELTED -> new Act(14 * Mth.sin(Mth.PI * Poses.ease(0, 14, t)), 0, none, none, none, none);
            // ravager: rears up and stamps
            case FLATTENED -> new Act(-30 * Poses.ease(2, 14, t) + 45 * Poses.ease(15, 19, t),
                    0.8F * (Poses.ease(2, 14, t) - Poses.ease(15, 19, t)), none, none, none, none);
            default -> new Act(Mth.sin(t * 0.3F) * 4, 0, none, none, none, none);
        };
    }

    private static ModelPart arm(EntityModel<?> model, boolean right) {
        if (model instanceof HumanoidModel<?> h) return right ? h.rightArm : h.leftArm;
        if (model instanceof HierarchicalModel<?> h) {
            String name = right ? "right_arm" : "left_arm";
            ModelPart root = h.root();
            if (root.hasChild(name)) return root.getChild(name);
        }
        return null;
    }

    private static ModelPart crossedArms(EntityModel<?> model) {
        if (model instanceof HierarchicalModel<?> h && h.root().hasChild("arms")) return h.root().getChild("arms");
        return null;
    }

    private static void scale(ModelPart part, float s) {
        if (part == null) return;
        part.xScale = s;
        part.yScale = s;
        part.zScale = s;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        DeadpoolClient.Scene scene = DeadpoolClient.sceneFor(event.getEntity().getId());
        if (scene == null) return;
        LivingEntity mob = event.getEntity();
        Act act = act(scene.kind(), scene.age(event.getPartialTick()));
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        float yaw = Mth.rotLerp(event.getPartialTick(), mob.yBodyRotO, mob.yBodyRot);
        stack.mulPose(Axis.YP.rotationDegrees(-yaw));
        stack.translate(0, act.rise(), 0);
        stack.mulPose(Axis.XP.rotationDegrees(act.lean()));
        stack.mulPose(Axis.YP.rotationDegrees(yaw));
        if (mob.isBaby()) return;
        EntityModel<?> model = event.getRenderer().getModel();
        if (!Float.isNaN(act.rx())) {
            scale(arm(model, true), 0);
            scale(crossedArms(model), 0);
        }
        if (!Float.isNaN(act.lx())) scale(arm(model, false), 0);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        DeadpoolClient.Scene scene = DeadpoolClient.sceneFor(event.getEntity().getId());
        if (scene == null) return;
        LivingEntity mob = event.getEntity();
        EntityModel<?> model = event.getRenderer().getModel();
        // Models are shared by every mob of the type, so always restore them.
        scale(arm(model, true), 1);
        scale(arm(model, false), 1);
        scale(crossedArms(model), 1);
        if (!mob.isBaby()) {
            Act act = act(scene.kind(), scene.age(event.getPartialTick()));
            drawArm(event, mob, model, true, act.rx(), act.rz());
            drawArm(event, mob, model, false, act.lx(), act.lz());
        }
        event.getPoseStack().popPose();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void drawArm(RenderLivingEvent<?, ?> event, LivingEntity mob, EntityModel<?> model,
                                boolean right, float x, float z) {
        ModelPart part = Float.isNaN(x) ? null : arm(model, right);
        if (part == null) return;
        ResourceLocation texture = ((LivingEntityRenderer) event.getRenderer()).getTextureLocation(mob);
        PoseStack stack = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        float yaw = Mth.rotLerp(event.getPartialTick(), mob.yBodyRotO, mob.yBodyRot);
        float size = mob instanceof WitherSkeleton ? 1.2F : 1.0F;

        stack.pushPose();
        stack.mulPose(Axis.YP.rotationDegrees(180 - yaw));
        stack.scale(-size, -size, size);
        stack.translate(0, -1.501F, 0);

        float ox = part.xRot, oy = part.yRot, oz = part.zRot;
        boolean visible = part.visible;
        part.xRot = x;
        part.yRot = 0;
        part.zRot = z;
        part.visible = true;
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        part.render(stack, out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);

        ItemStack held = mob.getMainHandItem();
        if (right && !held.isEmpty()) {
            part.translateAndRotate(stack);
            stack.mulPose(Axis.XP.rotationDegrees(-90));
            stack.mulPose(Axis.YP.rotationDegrees(180));
            stack.translate(1 / 16F, 0.125F, -0.625F);
            Minecraft.getInstance().getItemRenderer().renderStatic(held, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY, stack, buffers, mob.level(), mob.getId());
        }
        part.xRot = ox;
        part.yRot = oy;
        part.zRot = oz;
        part.visible = visible;
        stack.popPose();
    }
}
