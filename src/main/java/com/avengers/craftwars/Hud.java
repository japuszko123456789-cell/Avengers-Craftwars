package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Big inventory-style ability slots, a key guide above them and the web length ring. */
public class Hud implements IGuiOverlay {
    private static final int SLOT = 40, STEP = 43;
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
        int left0 = width - 4 * STEP - 3;
        int x = left0;
        // lift the bar above the hotbar on narrow screens
        int baseY = height - (width / 2 + 100 > left0 ? 98 : SLOT + 6);

        // guide
        String suit = "[" + name(ClientSetup.SUIT) + "] " + (Power.suited(mc.player) ? "Take off suit" : "Put on suit");
        String mask = "[" + name(ClientSetup.MASK) + "] " + (Power.masked(mc.player) ? "Take off mask" : "Put on mask");
        String more = "[" + name(ClientSetup.EMOTE) + "] Emotes   [" + name(ClientSetup.MENU) + "] Menu";
        int top = baseY - 58;
        McGui.panel(g, left0, top, width - 6, top + 43);
        g.drawString(font, suit, left0 + 6, top + 4, 0x303030, false);
        if (Power.suited(mc.player)) g.drawString(font, mask, left0 + 6, top + 17, 0x303030, false);
        g.drawString(font, more, left0 + 6, top + 30, 0x303030, false);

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
            g.pose().translate(x + SLOT / 2f, baseY + SLOT / 2f + (1 - in * in) * 70 - (active ? 4 : 0), 0);
            float scale = 1 + pop * 0.2f;
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-SLOT / 2f, -SLOT / 2f, 0);
            slot(g, 0, 0, SLOT, a, left, active);
            g.pose().translate(0, 0, 200);
            if (left > 0) {
                String text = left >= 100 ? String.valueOf(left / 20) : String.format("%.1f", left / 20f);
                g.drawCenteredString(font, text, SLOT / 2, SLOT / 2 - 4, 0xFFFFFF);
            }
            g.drawString(font, name(ClientSetup.KEYS[i]), 3, 3, 0xFFFFFF);
            if (a == Ability.BARRIER) { // like an item count
                String count = String.valueOf(ClientData.barriers.size());
                g.drawString(font, count, SLOT - 3 - font.width(count), 3, 0xFFFF55);
            }
            g.pose().popPose();
            x += STEP;
        }
        ring(g, font, width, height);
    }

    /** Ring of pixel blocks round the crosshair: the fuller it is, the closer you have pulled. */
    private static void ring(GuiGraphics g, Font font, int width, int height) {
        float pulled = ClientEvents.pulled();
        if (pulled < 0) return;
        final int blocks = 24;
        for (int i = 0; i < blocks; i++) {
            double a = i * Math.PI * 2 / blocks;
            int x = width / 2 + (int) Math.round(Math.sin(a) * 18), y = height / 2 - (int) Math.round(Math.cos(a) * 18);
            boolean on = i < Math.round(pulled * blocks);
            g.fill(x - 2, y - 2, x + 2, y + 2, 0xFF000000);
            g.fill(x - 1, y - 1, x + 1, y + 1, on ? 0xFFFF3344 : 0xFF9A9A9A);
        }
        g.drawCenteredString(font, ClientEvents.ropeText(), width / 2, height / 2 + 24, 0xFFFFFF);
    }

    private static String name(net.minecraft.client.KeyMapping key) {
        return key.getTranslatedKeyMessage().getString();
    }

    public static void slot(GuiGraphics g, int x, int y, int size, Ability a, int left, boolean active) {
        McGui.slot(g, x, y, size, active ? 0xFFFFFF55 : left > 0 ? 0xFF000000 : 0xFFD32030);
        McGui.icon(g, a.icon, x + 2, y + 2, size - 4);
        if (left > 0) { // grey shutter draining downwards
            int shut = Mth.ceil((size - 4) * Math.min(1f, left / (float) a.cooldown));
            g.pose().pushPose();
            g.pose().translate(0, 0, 180);
            g.fill(x + 2, y + size - 2 - shut, x + size - 2, y + size - 2, 0xB0202020);
            g.pose().popPose();
        }
    }
}
