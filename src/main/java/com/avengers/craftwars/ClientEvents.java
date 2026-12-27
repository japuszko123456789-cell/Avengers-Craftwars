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
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaternionf;
import org.joml.Vector3f;

@Mod.EventBusSubscriber(modid = CraftwarsMod.ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static Vec3 anchor;      // where your swing web is stuck
    private static double rope;
    private static boolean swingWasDown;
    private static Vec3 zipTarget;
    private static int zipTicks;

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientData.clear();
        Ropes.clear();
        anchor = null;
        zipTarget = null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.isPaused()) return;

        ClientData.ticks++;
        for (AbstractClientPlayer other : mc.level.players()) {
            Power.setFlags(other, ClientData.FLAGS.getOrDefault(other.getUUID(), 0));
        }
        for (int i = 0; i < ClientData.COOLDOWN.length; i++) if (ClientData.COOLDOWN[i] > 0) ClientData.COOLDOWN[i]--;
        if (ClientData.senseTicks > 0) ClientData.senseTicks--;

        while (ClientSetup.MENU.consumeClick()) mc.setScreen(new AbilityScreen());

        boolean able = Power.has(player) && !player.isSpectator() && player.isAlive() && !ClientData.cocooned(player);
        if (able) {
            while (ClientSetup.MASK.consumeClick()) Network.send(new Network.Toggle(Power.MASK_OFF));
            while (ClientSetup.SUIT.consumeClick()) Network.send(new Network.Toggle(Power.SUIT_OFF));
            climb(mc, player);
            swing(mc, player);
            barrierOrZip(mc, player);
            zip(player);
            while (ClientSetup.KEYS[Ability.SHOT.ordinal()].consumeClick()) use(Ability.SHOT);
            while (ClientSetup.KEYS[Ability.COCOON.ordinal()].consumeClick()) use(Ability.COCOON);
        } else {
            release(player, false);
            zipTarget = null;
        }
        // Barriers push your own player here, because you control your own movement
        if (!player.isSpectator() && !player.getAbilities().flying) {
            for (Barrier b : ClientData.barriers) {
                if (b.bounds().intersects(player.getBoundingBox())) b.push(player);
            }
        }
        Ropes.tick();
    }

    private static void use(Ability ability) {
        if (ClientData.COOLDOWN[ability.ordinal()] <= 0) Network.send(new Network.Use(ability.ordinal()));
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

        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!mc.level.noCollision(player, player.getBoundingBox().move(dir.getStepX() * 0.15, 0, dir.getStepZ() * 0.15))) {
                player.yBodyRot = dir.toYRot();
                break;
            }
        }
        if (up > 0 && mc.level.noCollision(player, player.getBoundingBox().inflate(0.1, 0, 0.1).move(0, 0.6, 0))) {
            Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
            player.setDeltaMovement(look.x * 0.25, 0.42, look.z * 0.25);
        }
    }

    private static void release(LocalPlayer player, boolean fling) {
        if (anchor == null) return;
        anchor = null;
        ClientData.SWINGS.remove(player.getUUID());
        ClientData.COOLDOWN[Ability.SWING.ordinal()] = Ability.SWING.cooldown;
        Network.send(new Network.SwingInput(false, Vec3.ZERO));
        if (fling) {
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(v.x * 1.2, v.y + 0.4, v.z * 1.2);
        }
    }

    private static void swing(Minecraft mc, LocalPlayer player) {
        boolean down = ClientSetup.KEYS[Ability.SWING.ordinal()].isDown() && mc.screen == null;
        boolean pressed = down && !swingWasDown;
        swingWasDown = down;

        if (anchor == null) {
            if (!down || ClientData.COOLDOWN[Ability.SWING.ordinal()] > 0 || player.isPassenger()
                    || player.getAbilities().flying) return;
            Vec3 found = findCeiling(mc, player);
            if (found == null) {
                if (pressed) player.displayClientMessage(Component.literal("No ceiling to web onto!"), true);
                return;
            }
            anchor = found;
            // Keep the rope short enough that you do not drag along the floor
            BlockHitResult floor = mc.level.clip(new ClipContext(player.position(), player.position().add(0, -40, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double clearance = anchor.y - floor.getLocation().y - 2.2;
            rope = Math.max(2.5, Math.min(player.position().distanceTo(anchor) * 0.9, clearance));
            zipTarget = null;
            if (player.onGround()) player.setDeltaMovement(player.getDeltaMovement().add(0, 0.6, 0));
            ClientData.SWINGS.put(player.getUUID(), anchor);
            Network.send(new Network.SwingInput(true, anchor));
            player.playSound(net.minecraft.sounds.SoundEvents.FISHING_BOBBER_THROW, 1f, 1.4f);
        }

        // Let go, or the ceiling block was broken
        BlockPos held = BlockPos.containing(anchor.x, anchor.y + 0.05, anchor.z);
        if (!down || mc.level.getBlockState(held).isAir()) {
            release(player, true);
            return;
        }

        Vec3 toAnchor = anchor.subtract(player.position());
        double distance = toAnchor.length();
        Vec3 dir = toAnchor.normalize();
        Vec3 v = player.getDeltaMovement();
        Vec3 look = player.getLookAngle();
        v = new Vec3(v.x * 1.07, v.y, v.z * 1.07).add(look.x * 0.07, look.y * 0.02, look.z * 0.07);
        if (distance > rope) {
            double outward = v.dot(dir);
            if (outward < 0) v = v.subtract(dir.scale(outward));
            v = v.add(dir.scale(Math.min((distance - rope) * 0.15, 0.4)));
        }
        if (mc.options.keyJump.isDown()) rope = Math.max(2.5, rope - 0.25); // Space reels in
        if (v.length() > 2.0) v = v.normalize().scale(2.0);
        player.setDeltaMovement(v);
        player.fallDistance = 0;
    }

    /** Only the underside of a block counts. Tries where you look, then higher and wider. */
    private static Vec3 findCeiling(Minecraft mc, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        for (float tilt : new float[]{0, 15, 30, 45, 60, 80, 110}) {
            for (float turn : new float[]{0, -20, 20}) {
                float pitch = Math.max(-90, Math.min(0, player.getXRot()) - tilt);
                Vec3 end = eye.add(Vec3.directionFromRotation(pitch, player.getYRot() + turn).scale(40));
                BlockHitResult hit = mc.level.clip(new ClipContext(eye, end,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.DOWN
                        && hit.getLocation().y > eye.y + 2) {
                    return hit.getLocation();
                }
            }
        }
        return null;
    }

    private static void barrierOrZip(Minecraft mc, LocalPlayer player) {
        while (ClientSetup.KEYS[Ability.BARRIER.ordinal()].consumeClick()) {
            if (!mc.options.keyShift.isDown()) {
                use(Ability.BARRIER);
                continue;
            }
            HitResult hit = player.pick(40, 1f, false);
            if (anchor == null && hit.getType() == HitResult.Type.BLOCK) {
                zipTarget = hit.getLocation();
                zipTicks = 0;
                Ropes.shoot(player.getId(), zipTarget, true);
            }
        }
    }

    private static void zip(LocalPlayer player) {
        if (zipTarget == null) return;
        Vec3 to = zipTarget.subtract(player.position());
        zipTicks++;
        if (to.length() < 1.8 || zipTicks > 30 || (zipTicks > 4 && player.horizontalCollision)) {
            zipTarget = null;
            player.setDeltaMovement(player.getDeltaMovement().scale(0.2).add(0, 0.4, 0));
            return;
        }
        player.setDeltaMovement(to.normalize().scale(1.4));
        player.fallDistance = 0;
    }

    /** Cocooned players cannot move. */
    @SubscribeEvent
    public static void input(MovementInputUpdateEvent event) {
        if (!ClientData.cocooned(event.getEntity())) return;
        var in = event.getInput();
        in.forwardImpulse = 0;
        in.leftImpulse = 0;
        in.jumping = false;
        in.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void world(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        WorldRender.render(event.getPoseStack(), event.getCamera().getPosition(), event.getPartialTick());
    }

    /** A cocooned creature is completely inside its cocoon. */
    @SubscribeEvent
    public static void hideCocooned(RenderLivingEvent.Pre<?, ?> event) {
        if (ClientData.cocooned(event.getEntity())) event.setCanceled(true);
    }

    /** Hide the normal skin; SuitLayer draws the suit instead. Armor and items still show. */
    @SubscribeEvent
    public static void hideSkin(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (Power.suited(player) && !player.isInvisible()) {
            PlayerModel<AbstractClientPlayer> model = event.getRenderer().getModel();
            model.setAllVisible(false);
            if (!Power.masked(player)) { // mask off: your own face
                model.head.visible = true;
                model.hat.visible = player.isModelPartShown(PlayerModelPart.HAT);
            }
        }
    }

    /** First person: both hands shoot and swing. */
    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !Power.has(player) || SuitLayer.model == null) return;
        ClientData.Act act = ClientData.act(player);
        boolean swinging = ClientData.SWINGS.containsKey(player.getUUID());
        boolean acting = act != null && act.type() != Abilities.ANIM_DODGE;
        if (!swinging && !acting) return;
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        float partial = event.getPartialTick();
        arm(player, true, partial, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        if (swinging || act.type() != Abilities.ANIM_BARRIER) {
            arm(player, false, partial, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        }
    }

    private static void arm(LocalPlayer player, boolean right, float partial, PoseStack pose,
                            MultiBufferSource buffers, int light) {
        Vec3 hand = Hands.view(player, right, partial);
        // Point the arm forward, or along the web while swinging
        Vector3f dir = new Vector3f(right ? -0.25f : 0.25f, 0.35f, -0.9f);
        Vec3 anchorAt = ClientData.SWINGS.get(player.getUUID());
        if (anchorAt != null && right) {
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
            Vec3 d = anchorAt.subtract(camera.getPosition()).normalize();
            Vector3f f = new Vector3f((float) d.x, (float) d.y, (float) d.z);
            dir = new Vector3f(-f.dot(camera.getLeftVector()), f.dot(camera.getUpVector()), -f.dot(camera.getLookVector()));
            dir.add(0, 0, -0.8f);
        }
        dir.normalize();

        PlayerModel<AbstractClientPlayer> model = SuitLayer.model;
        var part = right ? model.rightArm : model.leftArm;
        var sleeve = right ? model.rightSleeve : model.leftSleeve;
        for (var p : new net.minecraft.client.model.geom.ModelPart[]{part, sleeve}) {
            p.setPos(0, 0, 0);
            p.setRotation(0, 0, 0);
            p.visible = true;
        }
        pose.pushPose();
        float length = 10f / 16f;
        pose.translate(hand.x - dir.x * length, hand.y - dir.y * length, hand.z - dir.z * length);
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), dir));
        pose.translate(right ? 1f / 16f : -1f / 16f, 0, 0);
        var texture = Power.suited(player) ? SuitLayer.TEXTURE : player.getSkinTextureLocation();
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        part.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        sleeve.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** The resting first person arm wears the suit too. */
    @SubscribeEvent
    public static void restingArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        PlayerModel<AbstractClientPlayer> model = SuitLayer.model;
        if (!Power.suited(player) || model == null) return;
        boolean right = event.getArm() == HumanoidArm.RIGHT;
        var arm = right ? model.rightArm : model.leftArm;
        var sleeve = right ? model.rightSleeve : model.leftSleeve;
        model.attackTime = 0;
        model.crouching = false;
        model.swimAmount = 0;
        model.setupAnim(player, 0, 0, 0, 0, 0);
        arm.setPos(right ? -5 : 5, 2, 0);
        sleeve.setPos(right ? -5 : 5, 2, 0);
        arm.visible = true;
        sleeve.visible = true;
        arm.xRot = 0;
        sleeve.copyFrom(arm);
        VertexConsumer out = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(SuitLayer.TEXTURE));
        arm.render(event.getPoseStack(), out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        sleeve.render(event.getPoseStack(), out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        event.setCanceled(true);
    }
}
