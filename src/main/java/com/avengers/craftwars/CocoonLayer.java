package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.VillagerHeadModel;
import net.minecraft.client.model.WitchModel;
import net.minecraft.client.model.geom.ModelPart;
import java.util.ArrayList;
import java.util.List;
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

    private static void hide(List<ModelPart> hidden, ModelPart... parts) {
        for (ModelPart part : parts) {
            if (part.visible) {
                part.visible = false;
                hidden.add(part);
            }
        }
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, T entity, float limbSwing,
                       float limbSwingAmount, float partialTick, float age, float headYaw, float headPitch) {
        ClientData.Web web = ClientData.web(entity);
        ClientData.Wrapping wrapping = ClientData.wrapping(entity);
        int stage;
        if (web != null && web.cocoon()) stage = stage(web);
        else if (wrapping != null && wrapping.hits() > 0) stage = Math.max(1, 4 - wrapping.hits() / 2);
        else if (web != null) stage = 3;
        else return;
        ResourceLocation texture = new ResourceLocation(CraftwarsMod.ID, "textures/cocoon_" + stage + ".png");

        // Parts that are invisible on the real skin would show up as boxes, so hide them
        M model = getParentModel();
        List<ModelPart> hidden = new ArrayList<>();
        if (model instanceof HumanoidModel<?> human) hide(hidden, human.hat);
        if (model instanceof PlayerModel<?> p) hide(hidden, p.jacket, p.leftSleeve, p.rightSleeve, p.leftPants, p.rightPants);
        VillagerHeadModel villager = model instanceof VillagerHeadModel v && !(model instanceof WitchModel<?>) ? v : null;
        if (villager != null) villager.hatVisible(false);

        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(texture)), light,
                OverlayTexture.NO_OVERLAY, 1f, 1f, 1f, 1f);

        for (ModelPart part : hidden) part.visible = true;
        if (villager != null) villager.hatVisible(true);
    }
}
