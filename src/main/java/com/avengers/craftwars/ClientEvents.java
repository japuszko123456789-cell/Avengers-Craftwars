package com.avengers.craftwars;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderArmEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = CraftwarsMod.ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static final Set<UUID> POWERED = new HashSet<>();
    public static final int[] COOLDOWN = new int[Ability.values().length];

    private static Vec3 anchor;      // where the swing web is stuck
    private static double rope;
    private static Vec3 zipTarget;
    private static int zipTicks;

    public static void receive(UUID id, boolean powered) {
        if (powered) POWERED.add(id); else POWERED.remove(id);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) {
            Player player = mc.level.getPlayerByUUID(id);
            if (player != null) Power.set(player, powered);
        }
    }

    public static boolean isSwinging(Player player) {
        return anchor != null && player == Minecraft.getInstance().player;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        POWERED.clear();
        anchor = null;
        zipTarget = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;

        // Players are recreated on respawn or when they come into view
        for (AbstractClientPlayer other : mc.level.players()) {
            Power.set(other, POWERED.contains(other.getUUID()));
        }

        for (int i = 0; i < COOLDOWN.length; i++) if (COOLDOWN[i] > 0) COOLDOWN[i]--;

        while (ClientSetup.MENU.consumeClick()) mc.setScreen(new AbilityScreen());

        if (!Power.has(player) || player.isSpectator() || !player.isAlive()) {
            anchor = null;
            zipTarget = null;
            return;
        }

        climb(mc, player);
        swing(mc, player);
        zip(mc, player);

        while (ClientSetup.KEYS[Ability.SHOT.ordinal()].consumeClick()) fight(Ability.SHOT);
        while (ClientSetup.KEYS[Ability.YANK.ordinal()].consumeClick()) fight(Ability.YANK);
    }

    private static void fight(Ability ability) {
        if (COOLDOWN[ability.ordinal()] > 0) return;
        COOLDOWN[ability.ordinal()] = ability.cooldown;
        Network.send(ability);
    }

    private static void climb(Minecraft mc, LocalPlayer player) {
        if (anchor != null || zipTarget != null || !Power.climbing(player)) return;
        if (mc.options.keyDown.isDown()) return; // S lets go

        Vec3 v = player.getDeltaMovement();
        double up = 0;
        if (mc.options.keyShift.isDown()) up = -0.2;
        else if (mc.options.keyUp.isDown() || mc.options.keyJump.isDown()) up = 0.24;
        player.setDeltaMovement(v.x * 0.8, up, v.z * 0.8);
        player.fallDistance = 0;

        // Turn the body to face the wall
        BlockPos feet = player.blockPosition();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!mc.level.noCollision(player, player.getBoundingBox().move(dir.getStepX() * 0.15, 0, dir.getStepZ() * 0.15))) {
                player.yBodyRot = dir.toYRot();
                break;
            }
        }

        // Pop over the top of the wall
        if (up > 0 && mc.level.noCollision(player, player.getBoundingBox().inflate(0.1, 0, 0.1).move(0, 0.6, 0))) {
            Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
            player.setDeltaMovement(look.x * 0.25, 0.42, look.z * 0.25);
        }
    }

    private static void swing(Minecraft mc, LocalPlayer player) {
        int id = Ability.SWING.ordinal();
        boolean held = ClientSetup.KEYS[id].isDown() && mc.screen == null;

        if (anchor == null) {
            if (!held || COOLDOWN[id] > 0 || player.isPassenger() || player.getAbilities().flying) return;
            anchor = findAnchor(mc, player);
            rope = Math.max(4, player.position().distanceTo(anchor) * 0.9);
            zipTarget = null;
            if (player.onGround()) player.setDeltaMovement(player.getDeltaMovement().add(0, 0.6, 0));
            Network.send(Ability.SWING);
        }

        if (!held) { // cooldown only starts once you stop swinging
            anchor = null;
            COOLDOWN[id] = Ability.SWING.cooldown;
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(v.x * 1.15, v.y + 0.35, v.z * 1.15);
            return;
        }

        Vec3 toAnchor = anchor.subtract(player.position());
        double distance = toAnchor.length();
        Vec3 dir = toAnchor.normalize();
        Vec3 v = player.getDeltaMovement();

        // Keep momentum (beats air drag) and let the player steer by looking
        v = new Vec3(v.x * 1.07, v.y, v.z * 1.07).add(player.getLookAngle().scale(0.06));

        // Rope tension: stop moving away from the anchor, so you arc like a pendulum
        if (distance > rope) {
            double outward = v.dot(dir);
            if (outward < 0) v = v.subtract(dir.scale(outward));
            v = v.add(dir.scale(Math.min((distance - rope) * 0.15, 0.4)));
        }
        rope = Math.max(4, rope - 0.12);
        if (v.length() > 2.0) v = v.normalize().scale(2.0);
        player.setDeltaMovement(v);
        player.fallDistance = 0;
    }

    /** Aim assist: tries where you look, then higher up, then makes a point in the sky. */
    private static Vec3 findAnchor(Minecraft mc, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        for (float tilt : new float[]{0, 15, 30, 45, 60}) {
            float pitch = Math.max(-89, player.getXRot() - tilt);
            Vec3 end = eye.add(Vec3.directionFromRotation(pitch, player.getYRot()).scale(48));
            BlockHitResult hit = mc.level.clip(new ClipContext(eye, end,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getLocation().y > eye.y + 3) return hit.getLocation();
        }
        Vec3 forward = Vec3.directionFromRotation(0, player.getYRot());
        return eye.add(forward.scale(12)).add(0, 16, 0);
    }

    private static void zip(Minecraft mc, LocalPlayer player) {
        int id = Ability.ZIP.ordinal();
        while (ClientSetup.KEYS[id].consumeClick()) {
            if (COOLDOWN[id] > 0 || anchor != null) continue;
            HitResult hit = player.pick(40, 1f, false);
            if (hit.getType() != HitResult.Type.BLOCK) continue; // no cooldown on a miss
            zipTarget = hit.getLocation();
            zipTicks = 0;
            COOLDOWN[id] = Ability.ZIP.cooldown;
            Network.send(Ability.ZIP);
        }
        if (zipTarget == null) return;

        Vec3 to = zipTarget.subtract(player.position());
        zipTicks++;
        if (to.length() < 1.8 || zipTicks > 30 || (zipTicks > 4 && player.horizontalCollision)) {
            zipTarget = null;
            player.setDeltaMovement(player.getDeltaMovement().scale(0.2).add(0, 0.4, 0));
            return;
        }
        player.setDeltaMovement(to.normalize().scale(1.5));
        player.fallDistance = 0;
    }

    /** Draws your web line while swinging or zipping. */
    @SubscribeEvent
    public static void drawWeb(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 target = anchor != null ? anchor : zipTarget;
        if (target == null || mc.player == null) return;

        float partial = event.getPartialTick();
        Vec3 look = Vec3.directionFromRotation(0, mc.player.getViewYRot(partial));
        Vec3 right = new Vec3(-look.z, 0, look.x);
        Vec3 hand = mc.player.getPosition(partial).add(0, 1.2, 0).add(right.scale(0.35)).add(look.scale(0.3));
        Vec3 camera = event.getCamera().getPosition();

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(RenderType.lines());
        Vec3 n = target.subtract(hand).normalize();
        for (int i = -1; i <= 1; i++) {
            double off = i * 0.012;
            line(pose, lines, hand.add(0, off, 0), n);
            line(pose, lines, target.add(0, off, 0), n);
        }
        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    private static void line(PoseStack pose, VertexConsumer out, Vec3 p, Vec3 n) {
        out.vertex(pose.last().pose(), (float) p.x, (float) p.y, (float) p.z)
                .color(240, 240, 240, 255)
                .normal(pose.last().normal(), (float) n.x, (float) n.y, (float) n.z)
                .endVertex();
    }

    /** Hide the normal skin; SuitLayer draws the suit instead. Armor and items still show. */
    @SubscribeEvent
    public static void hideSkin(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (Power.has(player) && !player.isInvisible()) {
            event.getRenderer().getModel().setAllVisible(false);
        }
    }

    /** First person arm wears the suit too. */
    @SubscribeEvent
    public static void arm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        PlayerModel<AbstractClientPlayer> model = SuitLayer.model;
        if (!Power.has(player) || model == null) return;
        boolean right = event.getArm() == HumanoidArm.RIGHT;
        var arm = right ? model.rightArm : model.leftArm;
        var sleeve = right ? model.rightSleeve : model.leftSleeve;
        model.attackTime = 0;
        model.crouching = false;
        model.swimAmount = 0;
        model.setupAnim(player, 0, 0, 0, 0, 0);
        arm.visible = true;
        sleeve.visible = true;
        arm.xRot = 0;
        sleeve.xRot = 0;
        VertexConsumer out = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(SuitLayer.TEXTURE));
        arm.render(event.getPoseStack(), out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        sleeve.render(event.getPoseStack(), out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        event.setCanceled(true);
    }
}
