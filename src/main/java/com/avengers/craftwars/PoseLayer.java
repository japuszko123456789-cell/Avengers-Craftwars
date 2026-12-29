package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Runs before every other layer and puts our pose on the player's own model, so worn armour,
 * held items and anything else drawn on top move exactly like the body does.
 */
public class PoseLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    private static final Set<Object> MODELS = Collections.newSetFromMap(new WeakHashMap<>());

    private PoseLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
        super(parent);
    }

    /** Puts the layer at the front of the renderer's list. */
    @SuppressWarnings("unchecked")
    static void addFirst(LivingEntityRenderer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> renderer) {
        try {
            var field = ObfuscationReflectionHelper.findField(LivingEntityRenderer.class, "f_115291_"); // layers
            ((List<Object>) field.get(renderer)).add(0, new PoseLayer(renderer));
            MODELS.add(renderer.getModel());
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().error("Armour will not follow hero poses", e);
        }
    }

    static boolean posed(PlayerModel<AbstractClientPlayer> model) {
        return MODELS.contains(model);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, AbstractClientPlayer player,
                       float limbSwing, float limbSwingAmount, float partialTick, float age,
                       float headYaw, float headPitch) {
        if (!Power.has(player) || player.isSpectator()) return;
        PlayerModel<AbstractClientPlayer> model = getParentModel();
        SuitLayer.pose(model, player, partialTick, age);
        model.hat.copyFrom(model.head);
    }

    /** Vanilla does not reset everything our poses move, and the model is shared between players. */
    static void reset(PlayerModel<?> model) {
        model.head.x = model.head.z = model.head.zRot = 0;
        model.body.x = model.body.z = model.body.zRot = 0;
        model.rightLeg.x = -1.9f;
        model.leftLeg.x = 1.9f;
    }
}
