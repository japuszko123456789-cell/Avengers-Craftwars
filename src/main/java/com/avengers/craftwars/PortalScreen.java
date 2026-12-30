package com.avengers.craftwars;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.HashSet;
import java.util.Set;

/**
 * The sling ring minigame: four keys one after another. An outline closes in on each key,
 * and you press it as the two touch. One miss and the portal fails.
 */
public class PortalScreen extends Screen {
    /** Milliseconds: the outline reaches the key at APPROACH, and you may be this early or late. */
    private static final int APPROACH = 1400, EARLY = 220, LATE = 250, PAUSE = 350;
    private static final int KEY = 40, FAR = 150;

    private final String keys;
    private final Set<Integer> held = new HashSet<>();
    private int index;
    private long started = -1, finishedAt;
    private boolean won, over;

    public PortalScreen(String keys) {
        super(Component.literal("Sling ring"));
        this.keys = keys;
    }

    public static void open(Network.PortalGame m) {
        net.minecraft.client.Minecraft.getInstance().setScreen(new PortalScreen(m.keys()));
    }

    private long time() {
        return Util.getMillis() - started;
    }

    private void finish(boolean success) {
        if (over) return;
        over = true;
        won = success;
        finishedAt = Util.getMillis();
        Network.send(new Network.PortalResult(success));
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(
                success ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.FIRE_EXTINGUISH, success ? 1.2f : 1.4f));
    }

    @Override
    public boolean keyPressed(int code, int scan, int modifiers) {
        if (!held.add(code)) return true; // key repeat
        if (over) return true;
        if (code == GLFW.GLFW_KEY_ESCAPE) {
            finish(false);
            onClose();
            return true;
        }
        String name = GLFW.glfwGetKeyName(code, scan);
        // letters are matched by what is printed on your keyboard, else by position
        char pressed = name != null && name.length() == 1 && Character.isLetter(name.charAt(0))
                && name.charAt(0) < 128 ? Character.toUpperCase(name.charAt(0)) : (char) code;
        if (started < 0) return true;
        long t = time();
        if (t < 0) return true; // between two keys
        com.mojang.logging.LogUtils.getLogger().info("PRESS {} want {} t={}", pressed, keys.charAt(index), t);
        if (pressed != keys.charAt(index) || t < APPROACH - EARLY || t > APPROACH + LATE) {
            finish(false);
            return true;
        }
        index++;
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1f + index * 0.15f));
        if (index >= keys.length()) finish(true);
        else started = Util.getMillis() + PAUSE;
        return true;
    }

    @Override
    public boolean keyReleased(int code, int scan, int modifiers) {
        held.remove(code);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (started < 0) {
            started = Util.getMillis() + PAUSE; // the clock starts once you can see it
            com.mojang.logging.LogUtils.getLogger().info("MINIGAME {}", keys.toLowerCase());
        }
        if (!over && time() > APPROACH + LATE) finish(false);
        if (over && Util.getMillis() - finishedAt > (won ? 450 : 900)) {
            onClose();
            return;
        }
        int cx = width / 2, cy = height / 2;
        g.fill(0, 0, width, height, 0x60000000);
        g.drawCenteredString(font, "Press each key when the outline touches it", cx, cy - 92, 0xFFE0A0);
        for (int i = 0; i < keys.length(); i++) {
            int x = cx - 34 + i * 18;
            g.fill(x, cy + 78, x + 14, cy + 82, i < index ? 0xFFFFA428 : 0xFF505050);
        }
        int shown = Math.min(index, keys.length() - 1);
        long t = time();
        boolean now = !over && t >= APPROACH - EARLY && t <= APPROACH + LATE;
        int face = over ? won ? 0xFF2E7D32 : 0xFF8B1E1E : 0xFF303030;
        g.fill(cx - KEY / 2, cy - KEY / 2, cx + KEY / 2, cy + KEY / 2, 0xFFB0B0B0);
        g.fill(cx - KEY / 2 + 2, cy - KEY / 2 + 2, cx + KEY / 2 - 2, cy + KEY / 2 - 4, face);
        g.pose().pushPose();
        g.pose().translate(cx, cy - 1, 0);
        g.pose().scale(2.5f, 2.5f, 1);
        String letter = String.valueOf(keys.charAt(shown));
        g.drawString(font, letter, -font.width(letter) / 2 + 0, -4, 0xFFFFFF);
        g.pose().popPose();
        if (!over && t >= 0) {
            float progress = Mth.clamp(t / (float) APPROACH, 0, 1.2f);
            int half = Math.max(KEY / 2, Math.round(Mth.lerp(progress, FAR / 2f, KEY / 2f + 1)));
            outline(g, cx, cy, half + 1, now ? 0xFF55FF55 : 0xFFFFA428);
        }
        if (over) {
            g.drawCenteredString(font, won ? "Portal opening!" : "Missed!", cx, cy + 62, won ? 0x7CFF7C : 0xFF6A5A);
        }
    }

    private static void outline(GuiGraphics g, int cx, int cy, int half, int colour) {
        g.fill(cx - half, cy - half, cx + half, cy - half + 2, colour);
        g.fill(cx - half, cy + half - 2, cx + half, cy + half, colour);
        g.fill(cx - half, cy - half, cx - half + 2, cy + half, colour);
        g.fill(cx + half - 2, cy - half, cx + half, cy + half, colour);
    }

    /** Closed some other way, such as dying: that counts as a miss. */
    @Override
    public void removed() {
        if (!over) {
            over = true;
            Network.send(new Network.PortalResult(false));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
