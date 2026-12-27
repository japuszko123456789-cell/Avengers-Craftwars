package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Small inventory slots in the corner, a two-line suit guide and the web length ring. */
public class Hud implements IGuiOverlay {
    private static final int SLOT = 34, STEP = 36;
    private static final int GRAY_PURPLE = 0xA594BC, GRAY_BLUE = 0x93AFC9;
    private final int[] readyAt = new int[Ability.values().length];
    private final int[] usedAt = new int[Ability.values().length];
    private final boolean[] cooling = new boolean[Ability.values().length];
    private int shownAt = -1, namedAt = -100;
    private String named = "";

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
        Hero hero = Power.hero(mc.player);
        int left0 = width - hero.abilities.length * STEP - 2;
        // on narrow screens sit above the hotbar and hearts
        int baseY = height - (width / 2 + 95 > left0 ? 62 + SLOT : SLOT + 4);

        int x = left0;
        for (Ability a : hero.abilities) {
            int i = a.ordinal();
            int left = ClientData.COOLDOWN[i];
            if (left > 0 && !cooling[i]) {
                cooling[i] = true;
                usedAt[i] = ClientData.ticks;
                named = a.title;
                namedAt = ClientData.ticks;
            } else if (left <= 0 && cooling[i]) {
                cooling[i] = false;
                readyAt[i] = ClientData.ticks;
                if (a.cooldown > 20) mc.getSoundManager().play(SimpleSoundInstance.forUI(Sounds.READY.get(), 1f));
            }
            float in = Mth.clamp((time - shownAt - i * 2) / 8f, 0, 1);
            float ready = Math.max(0, 1 - (time - readyAt[i]) / 8f);
            float press = Math.max(0, 1 - (time - usedAt[i]) / 5f);
            boolean active = a == Ability.SWING && ClientData.SWINGS.containsKey(mc.player.getUUID())
                    || a == Ability.BARRIER && ClientData.TETHERS.containsKey(mc.player.getUUID());
            float lift = active ? 4 + Mth.sin(time * 0.4f) : 0;

            g.pose().pushPose();
            g.pose().translate(x + SLOT / 2f, baseY + SLOT / 2f + (1 - in * in) * 60 - lift, 0);
            float scale = 1 + ready * 0.25f - press * 0.15f;
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-SLOT / 2f, -SLOT / 2f, 0);
            slot(g, 0, 0, SLOT, a, left, active);
            g.pose().translate(0, 0, 200);
            if (ready > 0) g.fill(1, 1, SLOT - 1, SLOT - 1, (int) (ready * 150) << 24 | 0xFFFFFF);
            if (left > 0) {
                String text = left >= 100 ? String.valueOf(left / 20) : String.format("%.1f", left / 20f);
                g.drawCenteredString(font, text, SLOT / 2, SLOT / 2 - 4, 0xFFFFFF);
            }
            small(g, font, name(ClientSetup.KEYS[i]), 2, 2, 0xFFFFFF);
            if (a == Ability.BARRIER) small(g, font, String.valueOf(ClientData.myBarriers), SLOT - 7, SLOT - 8, 0xFFFF55);
            g.pose().popPose();
            x += STEP;
        }

        // guide: mask on top, suit underneath, no background
        float guideY = baseY - 12;
        String suit = "[" + name(ClientSetup.SUIT) + "] " + (Power.suited(mc.player) ? "Take off suit" : "Put on suit");
        small(g, font, suit, width - 4 - font.width(suit) * 0.75f, guideY, GRAY_PURPLE);
        if (Power.suited(mc.player)) {
            String mask = "[" + name(ClientSetup.MASK) + "] " + (Power.masked(mc.player) ? "Take off mask" : "Put on mask");
            small(g, font, mask, width - 4 - font.width(mask) * 0.75f, guideY - 9, GRAY_BLUE);
        }
        float shown = time - namedAt;
        if (shown < 30) { // the ability you just used pops up beside the slots
            int alpha = (int) (255 * Mth.clamp((30 - shown) / 10f, 0.1f, 1));
            float slide = Math.max(0, 4 - shown) * 4;
            small(g, font, named, left0 + slide, guideY, alpha << 24 | 0xFFFFFF);
        }
        ring(g, font, width, height);
    }

    private static void small(GuiGraphics g, Font font, String text, float x, float y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, text, 0, 0, colour);
        g.pose().popPose();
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
        McGui.icon(g, a.icon, x + 1, y + 1, size - 2);
        if (left > 0) { // grey shutter draining downwards
            int shut = Mth.ceil((size - 4) * Math.min(1f, left / (float) a.cooldown));
            g.pose().pushPose();
            g.pose().translate(0, 0, 180);
            g.fill(x + 2, y + size - 2 - shut, x + size - 2, y + size - 2, 0xB0202020);
            g.pose().popPose();
        }
    }
}
