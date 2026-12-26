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
import java.util.Map;
import java.util.HashMap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.InteractionHand;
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

    /** Body motion and arm angles. NaN leaves that arm alone. yaw turns both arms inward. */
    private record Act(float lean, float rise, float forward, float grow, float rx, float lx, float inward) {
        static Act body(float lean, float rise, float forward, float grow) {
            return new Act(lean, rise, forward, grow, Float.NaN, Float.NaN, 0);
        }

        static Act arms(float rx, float lx, float inward) {
            return new Act(0, 0, 0, 1, rx, lx, inward);
        }
    }

    private static Act act(Injury kind, float t, LivingEntity mob) {
        int pop = kind.pop;
        float in = Poses.ease(2, 12, t);
        float pull = Poses.ease(pop * 0.45F, Math.max(1, pop), t);
        float done = Poses.ease(pop + 6, pop + 16, t);
        return switch (kind.move) {
            case HOIST -> {
                float a = -Poses.golemArm(t, pop);
                yield Act.arms(a, a, 0.27F);
            }
            case TUG -> Act.arms((-1.45F - 0.15F * pull) * (1 - done), (-1.45F - 0.15F * pull) * (1 - done), 0.3F);
            case HEAD_PULL -> {
                float a = -1.15F * in - 0.65F * Poses.ease(14, 34, t) + 0.9F * done;
                yield Act.arms(a, a, 0.18F);
            }
            // one hand holds the collar while the other swings the axe twice
            case COLLAR -> {
                float swing = -2.8F * Poses.ease(30, pop - 3, t) + 2.0F * Poses.ease(pop - 3, pop, t)
                        - 2.0F * Poses.ease(pop + 6, pop + 15, t) + 2.0F * Poses.ease(pop + 15, pop + 18, t);
                yield Act.arms(swing * (1 - Poses.ease(pop + 22, pop + 30, t)),
                        -1.9F * in * (1 - Poses.ease(kind.scene - 14, kind.scene - 4, t)), 0.5F);
            }
            case CHOP -> {
                float raise = Poses.ease(10, pop - 5, t);
                float chop = Poses.ease(pop - 3, pop, t);
                yield Act.arms(-3.0F * raise + 2.2F * chop, -1.2F * in * (1 - chop), 0.2F);
            }
            case SHOT -> Act.arms(-1.5F, -1.45F, 0.3F);
            case DRAG -> Act.body(10 * in * (1 - done), 0.4F * Mth.sin(Mth.PI * Poses.ease(0, 12, t)),
                    -0.2F * pull * (1 - done), 1);
            case HEAD_THROW -> Act.body(0, Mth.sin(Mth.PI * Poses.ease(pop - 10, pop + 12, t)) * 0.7F,
                    0, 1);
            case SWALLOW -> { // swells up, slides over the player, then springs back after spitting
                float over = Poses.ease(4, 18, t) - Poses.ease(pop, pop + 8, t);
                float size = Math.max(1, 2.3F / Math.max(0.5F, mob.getBbWidth()));
                yield Act.body(0, 0, over * kind.reach, 1 + (size - 1) * over);
            }
            case SQUISH -> Act.body(-22 * Poses.ease(2, 14, t) + 30 * Poses.ease(16, 20, t) - 8 * Poses.ease(24, 30, t),
                    0.8F * (Poses.ease(2, 14, t) - Poses.ease(16, 20, t)), 0, 1);
            case TOSS -> Act.body(-14 * Mth.sin(Mth.PI * Poses.ease(0, 12, t)), 0, 0, 1);
            case SWARM -> Act.body(0, Math.abs(Mth.sin(t * 0.5F)) * 0.25F * (1 - done), 0, 1);
            default -> Act.body(0, 0, 0, 1);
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

    /** Items are taken out of the mob's hands for the draw, so nothing can appear twice. */
    private static final Map<Integer, ItemStack[]> HELD = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void pre(RenderLivingEvent.Pre<?, ?> event) {
        DeadpoolClient.Scene scene = DeadpoolClient.sceneFor(event.getEntity().getId());
        if (scene == null) return;
        LivingEntity mob = event.getEntity();
        Act act = act(scene.kind(), scene.age(event.getPartialTick()), mob);
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        float yaw = Mth.rotLerp(event.getPartialTick(), mob.yBodyRotO, mob.yBodyRot);
        stack.mulPose(Axis.YP.rotationDegrees(-yaw));
        stack.translate(0, act.rise(), act.forward());
        stack.mulPose(Axis.XP.rotationDegrees(act.lean()));
        stack.scale(act.grow(), act.grow(), act.grow());
        stack.mulPose(Axis.YP.rotationDegrees(yaw));

        EntityModel<?> model = event.getRenderer().getModel();
        if (mob.isBaby() || (Float.isNaN(act.rx()) && Float.isNaN(act.lx())) || arm(model, true) == null) return;
        HELD.put(mob.getId(), new ItemStack[]{mob.getMainHandItem(), mob.getOffhandItem()});
        mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        mob.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        for (ModelPart part : new ModelPart[]{arm(model, true), arm(model, false), crossedArms(model)}) {
            hide(part, true);
        }
    }

    private static void hide(ModelPart part, boolean hidden) {
        if (part == null) return;
        scale(part, hidden ? 0 : 1); // some models reset one of these two, never both
        part.visible = !hidden;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void post(RenderLivingEvent.Post<?, ?> event) {
        DeadpoolClient.Scene scene = DeadpoolClient.sceneFor(event.getEntity().getId());
        if (scene == null) return;
        LivingEntity mob = event.getEntity();
        ItemStack[] held = HELD.remove(mob.getId());
        if (held != null) {
            mob.setItemInHand(InteractionHand.MAIN_HAND, held[0]);
            mob.setItemInHand(InteractionHand.OFF_HAND, held[1]);
            EntityModel<?> model = event.getRenderer().getModel();
            ModelPart crossed = crossedArms(model);
            // Models are shared by every mob of the type, so always restore them.
            hide(arm(model, true), false);
            hide(arm(model, false), false);
            hide(crossed, false);
            if (crossed != null) crossed.visible = false;
            Act act = act(scene.kind(), scene.age(event.getPartialTick()), mob);
            boolean leftHanded = mob.getMainArm() == HumanoidArm.LEFT;
            drawArm(event, mob, model, true, act.rx(), -act.inward(), held[leftHanded ? 1 : 0]);
            drawArm(event, mob, model, false, act.lx(), act.inward(), held[leftHanded ? 0 : 1]);
        }
        event.getPoseStack().popPose();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void drawArm(RenderLivingEvent<?, ?> event, LivingEntity mob, EntityModel<?> model,
                                boolean right, float x, float turn, ItemStack held) {
        ModelPart part = arm(model, right);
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
        part.xRot = Float.isNaN(x) ? ox : x;
        part.yRot = Float.isNaN(x) ? oy : turn;
        part.zRot = Float.isNaN(x) ? oz : 0;
        part.visible = true;
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
        part.render(stack, out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);

        if (!held.isEmpty()) {
            part.translateAndRotate(stack);
            stack.mulPose(Axis.XP.rotationDegrees(-90));
            stack.mulPose(Axis.YP.rotationDegrees(180));
            stack.translate((right ? 1 : -1) / 16F, 0.125F, -0.625F);
            Minecraft.getInstance().getItemRenderer().renderStatic(held, right
                            ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND,
                    event.getPackedLight(), OverlayTexture.NO_OVERLAY, stack, buffers, mob.level(), mob.getId());
        }
        part.xRot = ox;
        part.yRot = oy;
        part.zRot = oz;
        part.visible = visible;
        stack.popPose();
    }
}
