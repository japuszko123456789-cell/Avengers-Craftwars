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
    private static double firedLength; // you can never let out more than this
    private static boolean swingWasDown;
    private static Vec3 zipTarget;
    private static int zipTicks;
    private static float climbPitch, climbPitchOld;

    /** Phase of the crawl: follows how far you have climbed, so hands do not slide. */
    public static float climbCycle(Player p, float partial) {
        double x = net.minecraft.util.Mth.lerp(partial, p.xo, p.getX());
        double y = net.minecraft.util.Mth.lerp(partial, p.yo, p.getY());
        double z = net.minecraft.util.Mth.lerp(partial, p.zo, p.getZ());
        return (float) ((x + y + z) * 3.6);
    }

    /** First person climbing arms, only with an empty main hand so items stay usable. */
    public static boolean climbArms(Player p) {
        return p.getMainHandItem().isEmpty() && !ClientData.SWINGS.containsKey(p.getUUID()) && Power.climbing(p);
    }
    private static float[] cocoonLook;
    private static int boingAt;
    private static double highest = -1.0E9;
    private static LocalPlayer body;

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientData.clear();
        Magic.clear();
        cocoonLook = null;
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
        Magic.tick();
        if (body != player) { // joined, respawned or changed dimension
            body = player;
            highest = player.getY();
            anchor = null;
            zipTarget = null;
            ClientData.SWINGS.remove(player.getUUID());
        }
        for (AbstractClientPlayer other : mc.level.players()) {
            Power.setFlags(other, ClientData.FLAGS.getOrDefault(other.getUUID(), 0));
        }
        for (int i = 0; i < ClientData.COOLDOWN.length; i++) if (ClientData.COOLDOWN[i] > 0) ClientData.COOLDOWN[i]--;
        if (ClientData.senseTicks > 0) ClientData.senseTicks--;

        while (ClientSetup.MENU.consumeClick()) mc.setScreen(new AbilityScreen());

        Motion.tick(mc.level.players());
        IronClient.tick(mc.level.players());
        freeze(player);
        webFlakes(mc);
        landing(player);
        boolean able = Power.has(player) && !player.isSpectator() && player.isAlive() && !ClientData.cocooned(player);
        if (able) {
            while (ClientSetup.MASK.consumeClick()) Network.send(new Network.Toggle(Power.MASK_OFF));
            while (ClientSetup.SUIT.consumeClick()) Network.send(new Network.Toggle(Power.SUIT_OFF));
        }
        if (able && Power.isSpider(player)) {
            climb(mc, player);
            swing(mc, player);
            lead(mc, player);
            barrierOrZip(mc, player);
            zip(player);
            while (ClientSetup.KEYS[2].consumeClick()) use(Ability.SHOT);
            while (ClientSetup.KEYS[3].consumeClick()) use(Ability.COCOON);
        } else {
            release(player, false);
            zipTarget = null;
            leadPrompt = null;
            ClientData.preview = null;
            if (able) ironKeys(player);
        }
        IronClient.fly(mc, player);
        chestLaserLook(player);
        // Barriers push your own player here, because you control your own movement
        if (!player.isSpectator()) {
            for (Barrier b : ClientData.barriers) {
                if (!b.bounds().intersects(player.getBoundingBox())) continue;
                Vec3 before = player.getDeltaMovement();
                b.push(player);
                // twang when you run into it
                if (before.distanceTo(player.getDeltaMovement()) > 0.08 && ClientData.ticks - boingAt > 12) {
                    boingAt = ClientData.ticks;
                    player.playSound(Sounds.BOING.get(), 0.8f, 0.9f + player.getRandom().nextFloat() * 0.3f);
                }
            }
        }
        Ropes.tick();

        // while climbing, the view tips the way you crawl (only with a camera setting on)
        float want = 0;
        if (Power.climbing(player) && (Settings.CAMERA_TILT.get() || Settings.CAMERA_ROLL.get())) {
            double moving = player.getY() - player.yo;
            want = moving > 0.05 ? -28 : moving < -0.05 ? 20 : -8;
        }
        climbPitchOld = climbPitch;
        climbPitch += (want - climbPitch) * 0.15f;
    }

    /** Land from 4 blocks or more and you roll out of it. */
    private static void landing(LocalPlayer player) {
        boolean safe = !Power.isSpider(player) || anchor != null || zipTarget != null || player.isInWater()
                || player.getAbilities().flying || player.isFallFlying() || player.isPassenger()
                || Power.climbing(player) || ClientData.cocooned(player);
        if (safe) {
            highest = player.getY();
        } else if (!player.onGround()) {
            highest = Math.max(highest, player.getY());
        } else {
            if (highest - player.getY() >= 4) {
                ClientData.ANIMS.put(player.getId(), new ClientData.Act(Abilities.ANIM_ROLL, ClientData.ticks, 12));
                Network.send(new Network.Roll());
                Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
                player.setDeltaMovement(look.x * 0.6, 0, look.z * 0.6);
                player.playSound(Sounds.ROLL.get(), 1f, 0.9f + player.getRandom().nextFloat() * 0.2f);
            }
            highest = player.getY();
        }
    }

    /** 0..1 through a landing roll, or -1. */
    public static float rollProgress(Player player, float partial) {
        ClientData.Act act = ClientData.act(player);
        if (act == null || act.type() != Abilities.ANIM_ROLL) return -1;
        return Math.min(1, (ClientData.ticks - act.start() + partial) / act.length());
    }

    /** A cocooned player cannot even look around. */
    private static void freeze(LocalPlayer player) {
        if (!ClientData.cocooned(player)) {
            cocoonLook = null;
            return;
        }
        if (cocoonLook == null) cocoonLook = new float[]{player.getYRot(), player.getXRot(), player.yBodyRot};
        player.setYRot(cocoonLook[0]);
        player.setXRot(cocoonLook[1]);
        player.yBodyRot = cocoonLook[2];
    }

    /** Pieces drop off a cocoon, faster as it falls apart. */
    private static void webFlakes(Minecraft mc) {
        for (var e : mc.level.entitiesForRendering()) {
            ClientData.Web web = ClientData.web(e);
            if (web == null || !web.cocoon() || Hands.firstPersonEntity(e)) continue;
            int stage = CocoonLayer.stage(web);
            if (stage > 0 && mc.level.random.nextInt(14 - stage * 3) == 0) {
                Ropes.bit(new Vec3(e.getRandomX(0.8), e.getRandomY(), e.getRandomZ(0.8)), Vec3.ZERO);
            }
        }
    }

    private static float lookFloor = 90, lookFloorOld = 90; // the furthest down you may look

    /** While the chest laser fires the view eases up to level and stays between there and the sky. */
    private static void chestLaserLook(LocalPlayer player) {
        lookFloorOld = lookFloor;
        ClientData.Act act = ClientData.act(player);
        if (act == null || act.type() != Abilities.ANIM_UNIBEAM) {
            lookFloor = lookFloorOld = 90;
            return;
        }
        if (lookFloor >= 90) lookFloor = lookFloorOld = Math.max(0, player.getXRot());
        lookFloor = lookFloor < 1 ? 0 : lookFloor * 0.72f;
        if (player.getXRot() > lookFloor) player.setXRot(lookFloor);
    }

    private static void ironKeys(LocalPlayer player) {
        Ability[] slots = Power.hero(player).loadout(Power.suited(player));
        for (int i = 0; i < slots.length; i++) {
            boolean pressed = false;
            while (ClientSetup.KEYS[i].consumeClick()) pressed = true;
            if (slots[i] == null) continue;
            // repulsors keep firing while the key is held
            if (pressed || slots[i] == Ability.BLASTER && ClientSetup.KEYS[i].isDown()) use(slots[i]);
        }
    }

    private static void use(Ability ability) {
        if (ClientData.COOLDOWN[ability.ordinal()] <= 0) {
            ClientData.COOLDOWN[ability.ordinal()] = 2; // until the server answers
            Network.send(new Network.Use(ability.ordinal()));
        }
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
        player.playSound(Sounds.RELEASE.get(), 0.7f, 0.9f + player.getRandom().nextFloat() * 0.3f);
        if (fling) {
            Vec3 v = player.getDeltaMovement();
            player.setDeltaMovement(v.x * 1.2, v.y + 0.4, v.z * 1.2);
        }
    }

    private static void swing(Minecraft mc, LocalPlayer player) {
        boolean down = ClientSetup.KEYS[Ability.SWING.ordinal()].isDown() && mc.screen == null;
        boolean pressed = down && !swingWasDown;
        swingWasDown = down;

        ClientData.preview = null;
        if (anchor == null) {
            boolean usable = ClientData.COOLDOWN[Ability.SWING.ordinal()] <= 0 && !player.isPassenger()
                    && !player.getAbilities().flying;
            if (!usable) return;
            if (nextToWall(player)) { // never swing while pressed against a wall
                if (pressed) player.displayClientMessage(Component.literal("Too close to a wall to swing"), true);
                return;
            }
            if (!down) { // show where the web would go
                if (!player.onGround()) ClientData.preview = findAnchor(mc, player);
                return;
            }
            Vec3 found = findAnchor(mc, player);
            if (found == null) {
                if (pressed) player.displayClientMessage(Component.literal("Nothing high enough to web onto!"), true);
                return;
            }
            // Keep the rope short enough that you do not drag along the floor
            BlockHitResult floor = mc.level.clip(new ClipContext(player.position(), player.position().add(0, -40, 0),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double clearance = found.y - floor.getLocation().y - 2.2;
            if (clearance < 2.5) {
                if (pressed) player.displayClientMessage(Component.literal("Not enough space to swing!"), true);
                return;
            }
            anchor = found;
            firedLength = Math.max(2.5, player.position().distanceTo(anchor));
            rope = Math.max(2.5, Math.min(firedLength * 0.9, clearance));
            zipTarget = null;
            if (player.onGround()) player.setDeltaMovement(player.getDeltaMovement().add(0, 0.6, 0));
            ClientData.SWINGS.put(player.getUUID(), anchor);
            player.stopUsingItem();
            ClientData.attachedAt = ClientData.ticks;
            Network.send(new Network.SwingInput(true, anchor));
            float pitch = 0.9f + player.getRandom().nextFloat() * 0.25f;
            player.playSound(Sounds.THWIP.get(), 0.8f, pitch);
            player.playSound(Sounds.STICK.get(), 0.6f, pitch);
            mc.getSoundManager().play(new WindSound(player));
        }

        if (nextToWall(player)) {
            Vec3 away = Motion.wallNormal(player);
            release(player, false);
            player.setDeltaMovement(away.x * 0.15, Math.min(0.1, player.getDeltaMovement().y), away.z * 0.15);
            return;
        }
        // Let go, or the ceiling block was broken
        if (!down || !attachedStill(mc)) {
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

    private static boolean nextToWall(LocalPlayer player) {
        return !player.onGround() && Motion.wallNormal(player) != null;
    }

    /** True while a block still touches the attach point. */
    private static boolean attachedStill(Minecraft mc) {
        return !mc.level.noCollision(new net.minecraft.world.phys.AABB(anchor, anchor).inflate(0.1));
    }

    /** Ceilings and high walls count. Tries where you look, then higher and wider. */
    private static Vec3 findAnchor(Minecraft mc, LocalPlayer player) {
        Vec3 eye = player.getEyePosition();
        for (float tilt : new float[]{0, 12, 25, 40, 60, 80}) {
            for (float turn : new float[]{0, -18, 18, -40, 40}) {
                float pitch = Math.max(-90, player.getXRot() - tilt);
                Vec3 end = eye.add(Vec3.directionFromRotation(pitch, player.getYRot() + turn).scale(40));
                BlockHitResult hit = mc.level.clip(new ClipContext(eye, end,
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() == Direction.UP) continue;
                double needed = hit.getDirection() == Direction.DOWN ? 2 : 3.5;
                if (hit.getLocation().y > eye.y + needed) return hit.getLocation();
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
                player.playSound(Sounds.THWIP.get(), 0.9f, 1.15f);
            }
        }
    }

    private static boolean leadKeyWasDown;
    /** What the lead key would do right now, or null to show no prompt. */
    static String leadPrompt;

    /** One press of the lead key: web the cocoon you look at, or let go. */
    private static void lead(Minecraft mc, LocalPlayer player) {
        boolean pressed = false;
        while (ClientSetup.LEAD.consumeClick()) pressed = true;
        boolean repeat = leadKeyWasDown; // holding the key must not flip it back and forth
        leadKeyWasDown = ClientSetup.LEAD.isDown();
        leadPrompt = null;
        if (!Power.isSpider(player) || player.isSpectator()) return;
        net.minecraft.world.entity.Entity aimed = aimedCocoon(mc, player);
        boolean mine = aimed != null && player.getUUID().equals(ClientData.LEASHED.get(aimed.getId()));
        boolean holding = ClientData.holdsLead(player);
        if (aimed != null) leadPrompt = mine ? "Unlead" : "Lead";
        else if (holding) leadPrompt = "Unlead";
        if (pressed && !repeat && leadPrompt != null) {
            Network.send(new Network.Leash(aimed != null ? aimed.getId() : -1)); // -1: let go of all
        }
    }

    private static net.minecraft.world.entity.Entity aimedCocoon(Minecraft mc, LocalPlayer player) {
        Vec3 start = player.getEyePosition(), end = start.add(player.getLookAngle().scale(12));
        var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(mc.level, player, start, end,
                new net.minecraft.world.phys.AABB(start, end).inflate(1), ClientData::cocooned);
        return hit == null || !player.hasLineOfSight(hit.getEntity()) ? null : hit.getEntity();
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

    /** Scroll up pulls you closer, scroll down lets web out. */
    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        if (anchor == null) return;
        rope = Math.max(2.5, Math.min(firedLength, rope - event.getScrollDelta() * 1.2));
        event.setCanceled(true); // do not switch hotbar slots
    }

    /** How far you have reeled in, 0..1, or -1 when not swinging. */
    public static float pulled() {
        if (anchor == null || firedLength <= 2.5) return anchor == null ? -1 : 1;
        return (float) Math.max(0, Math.min(1, (firedLength - rope) / (firedLength - 2.5)));
    }

    public static String ropeText() {
        return String.format("%.0f / %.0f", rope, firedLength);
    }

    /** No clicking with items while swinging; a left click on a web wall punches it. */
    @SubscribeEvent
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || player.isSpectator()) return;
        if (anchor != null) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        if (!event.isAttack()) return;
        Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
        double nearest = mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.MISS
                ? 4.5 : Math.min(4.5, mc.hitResult.getLocation().distanceTo(eye));
        Barrier target = null;
        for (Barrier b : ClientData.barriers) {
            double distance = b.hit(eye, look, nearest);
            if (distance >= 0) {
                nearest = distance;
                target = b;
            }
        }
        if (target == null) return;
        Network.send(new Network.Punch(target.id()));
        event.setSwingHand(true);
        event.setCanceled(true); // do not hit the block or mob behind
    }

    private static final java.util.Map<java.util.UUID, net.minecraft.world.item.ItemStack[]> HIDDEN = new java.util.HashMap<>();

    /** Third person: empty the hands for this one frame while swinging. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void hideItems(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        if (!ClientData.SWINGS.containsKey(p.getUUID()) && !Hulk.big(p) && !Groot.big(p)) return;
        var inventory = p.getInventory();
        HIDDEN.put(p.getUUID(), new net.minecraft.world.item.ItemStack[]{
                inventory.items.get(inventory.selected), inventory.offhand.get(0)});
        inventory.items.set(inventory.selected, net.minecraft.world.item.ItemStack.EMPTY);
        inventory.offhand.set(0, net.minecraft.world.item.ItemStack.EMPTY);
    }

    private static final java.util.Map<java.util.UUID, net.minecraft.world.item.ItemStack[]> ARMOUR = new java.util.HashMap<>();

    /** Plates made for a person would float around a tree: they still protect him, but are not drawn. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void hideArmour(RenderPlayerEvent.Pre event) {
        Player p = event.getEntity();
        if (!Groot.big(p)) return;
        var worn = p.getInventory().armor;
        ARMOUR.put(p.getUUID(), worn.toArray(new net.minecraft.world.item.ItemStack[0]));
        for (int i = 0; i < worn.size(); i++) worn.set(i, net.minecraft.world.item.ItemStack.EMPTY);
    }

    @SubscribeEvent
    public static void showArmour(RenderPlayerEvent.Post event) {
        var worn = ARMOUR.remove(event.getEntity().getUUID());
        if (worn == null) return;
        for (int i = 0; i < worn.length; i++) event.getEntity().getInventory().armor.set(i, worn[i]);
    }

    /** What a big hero is holding, so his own model can put it in the right hand: main, then off. */
    static net.minecraft.world.item.ItemStack[] held(Player p) {
        var held = HIDDEN.get(p.getUUID());
        return held != null ? held : new net.minecraft.world.item.ItemStack[]{p.getMainHandItem(), p.getOffhandItem()};
    }

    @SubscribeEvent
    public static void showItems(RenderPlayerEvent.Post event) {
        Player p = event.getEntity();
        var held = HIDDEN.remove(p.getUUID());
        if (held == null) return;
        var inventory = p.getInventory();
        inventory.items.set(inventory.selected, held[0]);
        inventory.offhand.set(0, held[1]);
    }

    /** Cocooned players cannot move. */
    @SubscribeEvent
    public static void input(MovementInputUpdateEvent event) {
        if (!ClientData.cocooned(event.getEntity()) && !IronClient.rooted(event.getEntity())) return;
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
        MagicRender.render(event.getPoseStack(), event.getCamera().getPosition(), event.getPartialTick());
    }

    /** Cocooned creatures cannot turn, but they thrash in bursts. */
    @SubscribeEvent
    public static void struggle(RenderLivingEvent.Pre<?, ?> event) {
        var e = event.getEntity();
        if (!ClientData.cocooned(e)) return;
        e.yBodyRot = e.yBodyRotO;
        e.yHeadRot = e.yHeadRotO = e.yBodyRot;
        e.setXRot(0);
        e.xRotO = 0;
        e.walkAnimation.setSpeed(0);
        float t = ClientData.ticks + event.getPartialTick() + e.getId() * 13;
        float burst = Math.max(0, (float) Math.sin(t * 0.11)); // thrash, rest, thrash
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(Math.sin(t * 1.9) * 0.05 * burst, 0, Math.cos(t * 2.3) * 0.05 * burst);
        pose.mulPose(new Quaternionf().rotationZ((float) Math.sin(t * 1.3) * 0.13f * burst));
        pose.mulPose(new Quaternionf().rotationX((float) Math.sin(t * 1.7) * 0.08f * burst));
    }

    @SubscribeEvent
    public static void struggleEnd(RenderLivingEvent.Post<?, ?> event) {
        if (ClientData.cocooned(event.getEntity())) event.getPoseStack().popPose();
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void lean(RenderPlayerEvent.Pre event) {
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        Player climber = event.getEntity();
        Direction wall = Power.climbing(climber) ? Power.wall(climber) : null;
        if (wall != null) { // chest to the wall
            climber.yBodyRot = climber.yBodyRotO = wall.toYRot();
            pose.translate(wall.getStepX() * 0.08, 0, wall.getStepZ() * 0.08);
        }
        float roll = rollProgress(event.getEntity(), event.getPartialTick());
        ClientData.Act act = ClientData.act(climber);
        if (act != null && act.type() == Abilities.ANIM_LAND) {
            float t = ClientData.ticks - act.start() + event.getPartialTick();
            pose.translate(0, -0.34 * IronClient.window(t, 0, 3, 23, 35), 0);
        }
        if (act != null && act.type() == Abilities.ANIM_LASERS) {
            float spin = IronMan.spin(ClientData.ticks - act.start() + event.getPartialTick());
            pose.mulPose(new Quaternionf().rotationY((float) -Math.toRadians(spin)));
        }
        if (roll >= 0) pose.translate(0, -0.45 * Math.sin(Math.PI * roll), 0); // close to the floor
        pose.translate(0, 0.9, 0);
        pose.mulPose(Motion.tilt(event.getEntity(), event.getPartialTick()));
        if (Power.isIron(climber)) pose.mulPose(IronClient.tilt(climber, event.getPartialTick()));
        pose.translate(0, -0.9, 0);
    }

    @SubscribeEvent
    public static void leanEnd(RenderPlayerEvent.Post event) {
        event.getPoseStack().popPose();
    }

    /** The camera follows your head through leans, flips and rolls. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void cameraLean(ViewportEvent.ComputeCameraAngles event) {
        float[] head = Motion.camera((float) event.getPartialTick());
        event.setPitch(event.getPitch() + head[0]);
        if (Minecraft.getInstance().getCameraEntity() == Minecraft.getInstance().player
                && Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
            float tip = net.minecraft.util.Mth.lerp((float) event.getPartialTick(), climbPitchOld, climbPitch);
            event.setPitch(net.minecraft.util.Mth.clamp(event.getPitch() + tip, -89, 89));
        }
        if (lookFloor < 90) {
            event.setPitch(Math.min(event.getPitch(),
                    net.minecraft.util.Mth.lerp((float) event.getPartialTick(), lookFloorOld, lookFloor)));
        }
        event.setRoll(event.getRoll() + head[1]);
        Cam.yaw = event.getYaw();
        Cam.pitch = event.getPitch();
        Cam.roll = event.getRoll();
    }

    @SubscribeEvent
    public static void cameraFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) return; // that one is for the hands
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            if (Settings.CAMERA_TILT.get()) {
                event.setFOV(event.getFOV() * (1 + Motion.speed(player, (float) event.getPartialTick()) * 0.12));
            }
        }
        Motion.worldFov = event.getFOV();
    }

    @SubscribeEvent
    public static void unpose(RenderPlayerEvent.Post event) {
        PoseLayer.reset(event.getRenderer().getModel());
    }

    /** Hide the vanilla model; SuitLayer redraws it posed. Armor and items still show. */
    @SubscribeEvent
    public static void hideSkin(RenderPlayerEvent.Pre event) {
        Player player = event.getEntity();
        if (Power.has(player) && !player.isInvisible() && !player.isSpectator()) {
            event.getRenderer().getModel().setAllVisible(false);
        }
    }

    /** Stopped time holds creatures still on your screen too. */
    @SubscribeEvent
    public static void stoppedTick(net.minecraftforge.event.entity.living.LivingEvent.LivingTickEvent event) {
        var e = event.getEntity();
        if (e.level().isClientSide && Magic.frozen(e) && !e.isDeadOrDying()) {
            Magic.hold(e);
            event.setCanceled(true);
        }
    }

    /** First person: both hands shoot and swing. */
    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || !Power.has(player) || SuitLayer.wide == null) return;
        if (Power.isIron(player)) {
            ironHands(event, player);
            return;
        }
        ClientData.Act act = ClientData.act(player);
        boolean swinging = ClientData.SWINGS.containsKey(player.getUUID());
        boolean tether = ClientData.TETHERS.containsKey(player.getUUID());
        boolean acting = act != null && act.type() != Abilities.ANIM_DODGE && act.type() != Abilities.ANIM_ROLL;
        boolean climbing = climbArms(player);
        boolean main = player.getMainArm() == HumanoidArm.RIGHT;
        if (!swinging && !acting && !tether && !climbing) {
            // the lead runs from your main hand
            if (ClientData.holdsLead(player) && event.getHand() == InteractionHand.MAIN_HAND
                    && player.getMainHandItem().isEmpty()) {
                event.setCanceled(true);
                arm(player, main, event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(),
                        event.getPackedLight());
            }
            return;
        }
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        float partial = event.getPartialTick();
        arm(player, true, partial, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        if (swinging || climbing || (acting && act.type() != Abilities.ANIM_BARRIER)) {
            arm(player, false, partial, event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
        }
    }

    /** Reaching for the gauntlets and repulsor shots. In the air your hands stay out of the way. */
    private static void ironHands(RenderHandEvent event, LocalPlayer player) {
        ClientData.Act act = ClientData.act(player);
        float partial = event.getPartialTick();
        float[] pieces = IronClient.pieces(player, partial);
        boolean calling = pieces != null && act.type() == Abilities.ANIM_SUIT_UP;
        boolean blast = act != null && (act.type() == Abilities.ANIM_BLAST_R || act.type() == Abilities.ANIM_BLAST_L);
        boolean away = IronClient.airborne(player)
                || act != null && (act.type() == Abilities.ANIM_LASERS || act.type() == Abilities.ANIM_UNIBEAM);
        if (!calling && !blast && !away) return;
        // a left hand shot on the ground leaves your right hand (and what it holds) where it is
        boolean leftShot = blast && !calling && !away && act.type() == Abilities.ANIM_BLAST_L;
        if (leftShot) {
            if (event.getHand() != InteractionHand.OFF_HAND) return;
            event.setCanceled(true);
        } else {
            event.setCanceled(true);
            if (event.getHand() != InteractionHand.MAIN_HAND) return;
        }
        PoseStack pose = event.getPoseStack();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();

        if (calling) {
            float t = ClientData.ticks - act.start() + partial;
            for (int i = 0; i < 2; i++) {
                boolean right = i == 0;
                double side = right ? 1 : -1;
                // hold the hand out, and lower it once the other one is done
                float out = IronClient.window(t, right ? 0 : 20, right ? 9 : 28, 62, 74);
                if (out <= 0) continue;
                Vec3 hand = new Vec3(side * 0.42, -0.9 + out * 0.55, -0.85);
                float in = pieces[i];
                armAt(player, right, hand, Vec3.ZERO, in >= 1 ? suitTexture(player) : player.getSkinTextureLocation(),
                        pose, buffers, light);
                if (in > 0 && in < 1) { // the gauntlet rockets in and clamps on
                    float left = (1 - in) * (1 - in);
                    Vec3 off = new Vec3(side * 0.9 * left, 0.7 * left, -4.0 * left);
                    armAt(player, right, hand, off, suitTexture(player), pose, buffers, light);
                    pose.pushPose();
                    pose.setIdentity();
                    Quads.fire(pose, buffers, hand.add(off), new Vec3(side * 0.2, 0.15, -1).normalize(),
                            0.25 + left, 0.2, ClientData.ticks + partial);
                    pose.popPose();
                }
            }
            return;
        }
        if (!blast) return;
        boolean right = act.type() == Abilities.ANIM_BLAST_R;
        Vec3 hand = Hands.view(player, right, partial);
        armAt(player, right, hand, Vec3.ZERO, suitTexture(player), pose, buffers, light);
        float since = ClientData.ticks - act.start() + partial;
        if (since >= IronMan.BLAST_FIRE && since < IronMan.BLAST_FIRE + 4) {
            Vec3 muzzle = hand.add(0, 0.05, -0.08);
            pose.pushPose();
            pose.setIdentity();
            Quads.halo(pose, buffers, muzzle, 0.22);
            pose.popPose();
        }
    }

    private static net.minecraft.resources.ResourceLocation suitTexture(Player player) {
        return Skins.suit((AbstractClientPlayer) player);
    }

    /** The arm always starts below the screen and stretches to the hand, so it never floats. */
    private static void arm(LocalPlayer player, boolean right, float partial, PoseStack pose,
                            MultiBufferSource buffers, int light) {
        armAt(player, right, Hands.view(player, right, partial), Vec3.ZERO,
                Power.suited(player) ? suitTexture(player) : player.getSkinTextureLocation(), pose, buffers, light);
    }

    /** offset moves the whole arm, shoulder and all, for a gauntlet that is still flying in. */
    private static void armAt(LocalPlayer player, boolean right, Vec3 to, Vec3 offset,
                              net.minecraft.resources.ResourceLocation texture, PoseStack pose,
                              MultiBufferSource buffers, int light) {
        Vector3f hand = to.toVector3f();
        Vector3f shoulder = new Vector3f(right ? 0.72f : -0.72f, -0.95f, -0.3f);
        Vector3f dir = new Vector3f(hand).sub(shoulder);
        float reach = dir.length();
        dir.normalize();
        shoulder.add(offset.toVector3f());

        PlayerModel<AbstractClientPlayer> model = SuitLayer.modelFor(player);
        var part = right ? model.rightArm : model.leftArm;
        var sleeve = right ? model.rightSleeve : model.leftSleeve;
        for (var p : new net.minecraft.client.model.geom.ModelPart[]{part, sleeve}) {
            p.setPos(0, 0, 0);
            p.setRotation(0, 0, 0);
            p.visible = true;
        }
        pose.pushPose();
        pose.setIdentity(); // no view bobbing or hand sway, so the web stays in the hand
        pose.translate(shoulder.x, shoulder.y, shoulder.z);
        pose.mulPose(new Quaternionf().rotationTo(new Vector3f(0, 1, 0), dir));
        pose.scale(1, reach / (10f / 16f), 1);
        pose.translate(right ? 1f / 16f : -1f / 16f, 0, 0);
        if (Hulk.big(player)) { // thicker arms
            float middle = right ? -1f / 16 : 1f / 16;
            pose.translate(middle, 0, 0);
            pose.scale(1.7f, 1, 1.7f);
            pose.translate(-middle, 0, 0);
        }
        VertexConsumer out = buffers.getBuffer(RenderType.entityTranslucent(texture));
        part.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        sleeve.render(pose, out, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    /** The resting first person arm wears the suit too. */
    @SubscribeEvent
    public static void restingArm(RenderArmEvent event) {
        AbstractClientPlayer player = event.getPlayer();
        PlayerModel<AbstractClientPlayer> model = SuitLayer.wide;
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
        event.getPoseStack().pushPose();
        if (Hulk.big(player)) {
            float middle = right ? -6f / 16 : 6f / 16;
            event.getPoseStack().translate(middle, 6f / 16, 0);
            event.getPoseStack().scale(1.6f, 1.1f, 1.6f);
            event.getPoseStack().translate(-middle, -6f / 16, 0);
        }
        VertexConsumer out = event.getMultiBufferSource().getBuffer(RenderType.entityTranslucent(suitTexture(player)));
        arm.render(event.getPoseStack(), out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        sleeve.render(event.getPoseStack(), out, event.getPackedLight(), OverlayTexture.NO_OVERLAY);
        event.getPoseStack().popPose();
        event.setCanceled(true);
    }
}
