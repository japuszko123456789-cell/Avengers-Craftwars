package com.avengers.craftwars.roster.client;

import com.avengers.craftwars.roster.CharacterDef;
import com.avengers.craftwars.roster.RosterEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

import java.util.Map;

/** Draws any character, whether it is a boss, a minion or a player. */
final class CharacterRenderer extends EntityRenderer<RosterEntity> {
    CharacterRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(RosterEntity entity, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        CharacterDef def = entity.def();
        if (def != null) {
            if (entity.animCount() != entity.clientAnimCount) {
                entity.clientAnimCount = entity.animCount();
                entity.clientAnim = entity.anim();
                entity.clientAnimStart = entity.tickCount;
            }
            draw(def, entity, partial, pose, buffers, light, entity.clientAnim,
                    (entity.tickCount - entity.clientAnimStart + partial) / 20f);
        }
        super.render(entity, yaw, partial, pose, buffers, light);
    }

    /** action is the current one-off animation and seconds how long it has been playing. */
    static void draw(CharacterDef def, LivingEntity entity, float partial, PoseStack pose, MultiBufferSource buffers,
                     int light, String action, float seconds) {
        GeoModel model = Assets.model(def.model);
        if (model == null) return;
        Map<String, Animations.Clip> clips = Assets.clips(def.animations);
        float age = (entity.tickCount + partial) / 20f;
        float walk = Mth.clamp(entity.walkAnimation.speed(partial) * 2, 0, 1);
        boolean flying = !entity.onGround() && clips.containsKey("fly")
                && entity.level().noCollision(entity, entity.getBoundingBox().move(0, -1.2, 0));
        Animations.Pose frame = new Animations.Pose();
        frame.add(clips.get("idle"), age, 1);
        if (flying) frame.add(clips.get("fly"), age, 1);
        else frame.add(clips.get("walk"), age, walk);
        boolean dead = entity.deathTime > 0;
        frame.add(clips.get(action), seconds, 1);

        float body = Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot);
        float head = Mth.rotLerp(partial, entity.yHeadRotO, entity.yHeadRot);
        if (!dead) { // a bone called "head" also follows the eyes
            frame.turnHead(Mth.wrapDegrees(head - body), Mth.lerp(partial, entity.xRotO, entity.getXRot()));
        }
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(180 - body));
        if (dead && !clips.containsKey("death")) pose.mulPose(Axis.ZP.rotationDegrees(Math.min(90, (entity.deathTime + partial) * 6)));
        pose.scale(def.scale, def.scale, def.scale);
        ResourceLocation texture = def.texture;
        model.render(pose, buffers.getBuffer(RenderType.entityTranslucent(texture)), light,
                LivingEntityRenderer.getOverlayCoords(entity, 0), frame);
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(RosterEntity entity) {
        CharacterDef def = entity.def();
        return def == null ? MissingTextureAtlasSprite.getLocation() : def.texture;
    }
}
