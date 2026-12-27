package com.avengers.craftwars;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Client side of the three emotes. */
public final class Emotes {
    public static final int HANG = 1, LANDING = 2, THWIP = 3;
    public static final String[] NAMES = {"Hang Around", "Hero Landing", "Thwip!"};
    public static final String[] ICONS = {"emote_hang", "emote_landing", "emote_thwip"};

    private static CameraType before;

    /** The ceiling above a player, or null if there is none within reach. */
    public static Vec3 ceiling(net.minecraft.world.entity.player.Player p) {
        Vec3 from = p.position().add(0, 1.5, 0);
        BlockHitResult hit = p.level().clip(new ClipContext(from, from.add(0, 7, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
    }

    public static void start(int id) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !Power.isSpider(player) || ClientData.cocooned(player)) return;
        if (!player.onGround() || ClientData.SWINGS.containsKey(player.getUUID())) {
            say(player, "Stand still on the ground to emote");
            return;
        }
        if (id == HANG) {
            Vec3 top = ceiling(player);
            if (top == null || top.y - player.getY() < 2.6) {
                say(player, "You need a ceiling 3 to 8 blocks high to hang from");
                return;
            }
        }
        if (before == null) before = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        ClientData.EMOTES.put(player.getUUID(), new ClientData.Emote(id, ClientData.ticks));
        Network.send(new Network.EmoteInput(id));
    }

    public static void stop() {
        Minecraft mc = Minecraft.getInstance();
        if (before != null) {
            mc.options.setCameraType(before);
            before = null;
        }
        if (mc.player != null && ClientData.EMOTES.remove(mc.player.getUUID()) != null) {
            Network.send(new Network.EmoteInput(0));
        }
    }

    /** Leaving the world: just give the camera back. */
    public static void reset() {
        if (before != null) Minecraft.getInstance().options.setCameraType(before);
        before = null;
    }

    /** Moving, jumping, sneaking, hitting or getting hurt ends your emote. */
    public static void tick(Minecraft mc, LocalPlayer player) {
        ClientData.Emote emote = ClientData.EMOTES.get(player.getUUID());
        if (emote == null) return;
        var o = mc.options;
        boolean busy = o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown()
                || o.keyJump.isDown() || o.keyShift.isDown() || o.keyAttack.isDown() || player.hurtTime > 0;
        if (ClientData.ticks - emote.start() > 5 && busy || !Power.isSpider(player)) stop();
    }

    private static void say(LocalPlayer player, String text) {
        player.displayClientMessage(Component.literal(text), true);
    }
}
