package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/** Paints webbing straight onto a creature's own model, so it fits every mob. */
public class CocoonLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    public CocoonLayer(RenderLayerParent<T, M> parent) {
        super(parent);
    }

    /** 0 = fully wrapped, 4 = nearly gone. */
    public static int stage(ClientData.Web web) {
        if (!web.cocoon()) return 3;
        float done = 1 - Mth.clamp((web.until() - ClientData.ticks) / 1200f, 0, 1);
        return done < 0.3f ? 0 : Math.min(4, 1 + (int) ((done - 0.3f) / 0.7f * 4));
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing,
                       float limbSwingAmount, float partialTick, float age, float headYaw, float headPitch) {
        ClientData.Web web = ClientData.web(entity);
        if (web == null) return;
        ResourceLocation texture = new ResourceLocation(CraftwarsMod.ID, "textures/cocoon_" + stage(web) + ".png");
        getParentModel().renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), light,
                OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);
    }
}
