package com.avengers.craftwars;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/**
 * The sling ring minigame: four keys one after another. An outline closes in on each key,
 * and you press it as the two touch. One miss and the portal fails.
 */
public class PortalScreen extends Screen {
    /** Milliseconds: the outline reaches the key at APPROACH, and you may be this early or late. */
    private static final int APPROACH = 1400, EARLY = 220, LATE = 250, PAUSE = 350;
    private static final int KEY = 34, FAR = 112;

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
        if (!success) burst(false);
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
        burst(true);
        if (index < keys.length()) Network.send(new Network.PortalProgress(index));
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

    /** A spark on the screen: where it started, how it flies and when. */
    private record Spark(float x, float y, float vx, float vy, long born, int life, int colour) {}

    private final List<Spark> sparks = new ArrayList<>();
    private long flashAt;
    private final Random random = new Random();

    private int middle() {
        return height - 76;
    }

    private void burst(boolean good) {
        flashAt = Util.getMillis();
        for (int i = 0; i < (good ? 70 : 45); i++) {
            double a = random.nextDouble() * Math.PI * 2;
            float speed = (good ? 60 : 20) + random.nextFloat() * (good ? 150 : 70);
            int colour = good ? random.nextInt(3) == 0 ? 0xFFF4B8 : 0xFF9420 : random.nextBoolean() ? 0x7A7470 : 0xB03A28;
            sparks.add(new Spark((float) (width / 2 + Math.cos(a) * KEY / 2), (float) (middle() + Math.sin(a) * KEY / 2),
                    (float) Math.cos(a) * speed, (float) Math.sin(a) * speed, flashAt, 300 + random.nextInt(400), colour));
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (started < 0) {
            started = Util.getMillis() + PAUSE;
            com.mojang.logging.LogUtils.getLogger().info("MINIGAME {}", keys.toLowerCase());
        }
        if (!over && time() > APPROACH + LATE) finish(false);
        if (over && Util.getMillis() - finishedAt > (won ? 450 : 900)) {
            onClose();
            return;
        }
        long clock = Util.getMillis();
        int cx = width / 2, cy = middle();
        g.fillGradient(0, height - 170, width, height, 0x00000000, 0x90000000);
        g.drawCenteredString(font, "Press each key when the ring touches it", cx, 12, 0xFFE0A0);
        for (int i = 0; i < keys.length(); i++) { // one little ring for each key, lit once hit
            ring(g, cx - 30 + i * 20, height - 12, 6, i < index ? 0xFFFFA428 : 0xFF606060, 16, 0, 2);
            if (i < index) ring(g, cx - 30 + i * 20, height - 12, 3, 0xFFFFE9A0, 8, clock / 200.0, 2);
        }
        long t = time();
        boolean now = !over && t >= APPROACH - EARLY && t <= APPROACH + LATE;

        // the medallion holding the letter, with sparks circling it
        int face = over ? won ? 0xFF2E7D32 : 0xFF6E1616 : 0xF0201408;
        for (int y = -KEY / 2; y < KEY / 2; y++) {
            int half = (int) Math.sqrt(KEY * KEY / 4.0 - (y + 0.5) * (y + 0.5));
            g.fill(cx - half, cy + y, cx + half, cy + y + 1, face);
        }
        ring(g, cx, cy, KEY / 2, 0xFFFFB030, 64, 0, 2);
        ring(g, cx, cy, KEY / 2 - 4, 0xA0FF8010, 24, -clock / 400.0, 1);
        for (int i = 0; i < 18; i++) {
            double life = (clock / 500.0 + i * 0.137) % 1;
            double a = i * 2.4 + clock / 260.0;
            double r = KEY / 2 + 1 + life * 9;
            dot(g, cx + Math.cos(a) * r, cy + Math.sin(a) * r, 2, (int) ((1 - life) * 255) << 24 | 0xFF9A28);
        }
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(2.2f, 2.2f, 1);
        String letter = String.valueOf(keys.charAt(Math.min(index, keys.length() - 1)));
        g.drawString(font, letter, -(font.width(letter) - 1) / 2, -3, 0xFFFFFF);
        g.pose().popPose();

        if (!over && t >= 0) { // the closing ring, trailing sparks
            float progress = Mth.clamp(t / (float) APPROACH, 0, 1.2f);
            int radius = Math.max(KEY / 2, Math.round(Mth.lerp(progress, FAR / 2f, KEY / 2f + 1)));
            int colour = now ? 0xFF55FF55 : 0xFFFFA428;
            ring(g, cx, cy, radius + 1, colour, 96, 0, 2);
            for (int i = 0; i < 40; i++) {
                double a = i * Math.PI / 20 + clock / 180.0, lag = (i * 0.317 + clock / 300.0) % 1;
                double r = radius + 2 + lag * 8;
                dot(g, cx + Math.cos(a - lag * 0.4) * r, cy + Math.sin(a - lag * 0.4) * r, lag < 0.3 ? 2 : 1,
                        (int) ((1 - lag) * 230) << 24 | (colour & 0xFFFFFF));
            }
        }

        float flash = 1 - (clock - flashAt) / 260f;
        if (flash > 0) { // a shockwave from each key
            ring(g, cx, cy, (int) (KEY / 2 + (1 - flash) * 46),
                    (int) (flash * 220) << 24 | (over && !won ? 0xC04030 : 0xFFD060), 96, 0, 2);
        }
        for (Iterator<Spark> it = sparks.iterator(); it.hasNext(); ) {
            Spark s = it.next();
            float age = (clock - s.born()) / 1000f, left = 1 - (clock - s.born()) / (float) s.life();
            if (left <= 0) {
                it.remove();
                continue;
            }
            for (int i = 0; i < 3; i++) { // a short streak behind each one
                float past = Math.max(0, age - i * 0.016f);
                dot(g, s.x() + s.vx() * past, s.y() + s.vy() * past + 120 * past * past, i == 0 ? 2 : 1,
                        (int) (left * (255 - i * 70)) << 24 | s.colour());
            }
        }
        if (over) {
            g.drawCenteredString(font, won ? "Portal open!" : "Missed!", cx, cy - 56, won ? 0x7CFF7C : 0xFF6A5A);
        }
    }

    private static void dot(GuiGraphics g, double x, double y, int size, int colour) {
        if ((colour >>> 24) < 8) return;
        int left = (int) Math.round(x - size / 2.0), top = (int) Math.round(y - size / 2.0);
        g.fill(left, top, left + size, top + size, colour);
    }

    private static void ring(GuiGraphics g, int cx, int cy, int radius, int colour, int dots, double turn, int size) {
        for (int i = 0; i < dots; i++) {
            double a = turn + i * Math.PI * 2 / dots;
            dot(g, cx + Math.cos(a) * radius, cy + Math.sin(a) * radius, size, colour);
        }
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
