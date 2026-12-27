package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Animated ability bar in the bottom right: slides in, fills up, pops when ready. */
public class Hud implements IGuiOverlay {
    private final int[] readyAt = new int[Ability.values().length];
    private final boolean[] cooling = new boolean[Ability.values().length];
    private int shownAt = -1;

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || !Power.has(mc.player)) {
            shownAt = -1;
            return;
        }
        if (shownAt < 0) shownAt = ClientData.ticks;
        float time = ClientData.ticks + partialTick;
        Font font = mc.font;
        int x = width - 4 * 30 - 6;
        int baseY = height - (width < 480 ? 74 : 40);
        for (Ability a : Ability.values()) {
            int i = a.ordinal();
            int left = ClientData.COOLDOWN[i];
            if (left > 0) cooling[i] = true;
            else if (cooling[i]) {
                cooling[i] = false;
                readyAt[i] = ClientData.ticks;
            }
            float in = Mth.clamp((time - shownAt - i * 2) / 8f, 0, 1);
            float pop = Math.max(0, 1 - (time - readyAt[i]) / 8f);
            boolean active = a == Ability.SWING && ClientData.SWINGS.containsKey(mc.player.getUUID())
                    || a == Ability.BARRIER && ClientData.TETHERS.containsKey(mc.player.getUUID());

            g.pose().pushPose();
            g.pose().translate(x + 14, baseY + 14 + (1 - in * in) * 60 - (active ? 4 : 0), 0);
            float scale = 1 + pop * 0.3f;
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-14, -14, 0);
            tile(g, 0, 0, a, left, time);
            if (left > 0) {
                String text = left >= 100 ? String.valueOf(left / 20) : String.format("%.1f", left / 20f);
                g.pose().translate(0, 0, 200);
                g.drawCenteredString(font, text, 14, 10, 0xFFFFFF);
            }
            g.pose().popPose();

            String key = ClientSetup.KEYS[i].getTranslatedKeyMessage().getString();
            g.drawCenteredString(font, key, x + 14, baseY - 11 - (active ? 4 : 0), active ? 0xFFDD55 : 0xFFFFFF);
            if (a == Ability.BARRIER) {
                for (int n = 0; n < 5; n++) {
                    g.fill(x + 2 + n * 5, baseY + 30, x + 6 + n * 5, baseY + 33,
                            n < ClientData.barriers.size() ? 0xFFFFFFFF : 0x60FFFFFF);
                }
            }
            x += 30;
        }
        float speed = Motion.speed(mc.player, partialTick);
        if (speed > 0.05f) { // swing speed meter under the crosshair
            int w = (int) (speed / 1.6f * 60);
            g.fill(width / 2 - 31, height / 2 + 14, width / 2 + 31, height / 2 + 18, 0x80000000);
            g.fill(width / 2 - w / 2, height / 2 + 15, width / 2 + w / 2, height / 2 + 17,
                    speed > 1.1f ? 0xFFFF3344 : 0xFFFFFFFF);
        }
    }

    public static void tile(GuiGraphics g, int x, int y, Ability a, int left, float time) {
        boolean ready = left <= 0;
        int glow = (int) (150 + 105 * Math.abs(Math.sin(time * 0.08 + a.ordinal())));
        int border = ready ? 0xFF000000 | glow << 16 | 0x2030 : 0xFF45455A;
        // cut corners
        g.fill(x + 3, y, x + 25, y + 28, border);
        g.fill(x, y + 3, x + 28, y + 25, border);
        g.fill(x + 1, y + 1, x + 27, y + 27, border);
        g.fillGradient(x + 2, y + 2, x + 26, y + 26, ready ? 0xFF2A4296 : 0xFF202438, 0xFF0A0E22);
        ResourceLocation icon = new ResourceLocation(CraftwarsMod.ID, "textures/gui/" + a.icon + ".png");
        g.blit(icon, x + 6, y + 6, 16, 16, 0f, 0f, 16, 16, 16, 16);
        if (!ready) { // clock-style sweep
            float fraction = Math.min(1, left / (float) a.cooldown);
            g.pose().pushPose();
            g.pose().translate(0, 0, 180);
            for (int px = 2; px < 26; px += 2) {
                for (int py = 2; py < 26; py += 2) {
                    double angle = Math.atan2(px - 13, -(py - 13)) / (Math.PI * 2);
                    if (angle < 0) angle += 1;
                    if (angle > 1 - fraction) g.fill(x + px, y + py, x + px + 2, y + py + 2, 0xB0000000);
                }
            }
            g.pose().popPose();
        }
    }
}
