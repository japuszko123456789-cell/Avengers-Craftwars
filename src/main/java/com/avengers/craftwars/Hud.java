package com.avengers.craftwars;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Bottom right corner: hero face, four ability slots with key caps and the suit guide above. */
public class Hud implements IGuiOverlay {
    private static final int SLOT = 26, STEP = 30, FACE = 20;
    private static final int GRAY_PURPLE = 0xA594BC, GRAY_BLUE = 0x93AFC9;
    private final int[] readyAt = new int[Ability.values().length];
    private final int[] usedAt = new int[Ability.values().length];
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
        leadPrompt(g, font, width, height);
        Hero hero = Power.hero(mc.player);
        Ability[] slots = hero.loadout(Power.suited(mc.player));
        int barWidth = FACE + 4 + slots.length * STEP - (STEP - SLOT);
        int left0 = width - barWidth - 4;
        // on narrow screens sit above the hotbar and hearts
        int slotY = height - SLOT - 3 - (width / 2 + 95 > left0 ? 62 : 0);
        float slideIn = 1 - Mth.clamp((time - shownAt) / 8f, 0, 1);

        g.pose().pushPose();
        g.pose().translate(slideIn * slideIn * (barWidth + 10), 0, 0);

        // hero face
        int faceY = slotY + SLOT - FACE;
        box(g, left0, faceY, FACE, 0xFF8B8B8B);
        ResourceLocation face = new ResourceLocation(CraftwarsMod.ID, "textures/gui/hero_" + hero.suit.getPath()
                .substring(hero.suit.getPath().lastIndexOf('/') + 1));
        g.blit(face, left0 + 2, faceY + 2, FACE - 4, FACE - 4, 0f, 0f, 45, 45, 45, 45);

        int x = left0 + FACE + 4;
        for (int slot = 0; slot < slots.length; slot++) {
            Ability a = slots[slot];
            if (a == null) { // nothing in this slot yet
                box(g, x, slotY, SLOT, 0xFF555555);
                x += STEP;
                continue;
            }
            int i = a.ordinal();
            int left = ClientData.COOLDOWN[i];
            if (left > 0 && !cooling[i]) {
                cooling[i] = true;
                usedAt[i] = ClientData.ticks;
            } else if (left <= 0 && cooling[i]) {
                cooling[i] = false;
                readyAt[i] = ClientData.ticks;
            }
            float ready = Math.max(0, 1 - (time - readyAt[i]) / 8f);
            float press = Math.max(0, 1 - (time - usedAt[i]) / 5f);
            boolean active = a == Ability.SWING && ClientData.SWINGS.containsKey(mc.player.getUUID())
                    || a == Ability.BARRIER && ClientData.TETHERS.containsKey(mc.player.getUUID())
                    || a == Ability.FLIGHT && Power.flying(mc.player)
                    || a == Ability.TIME && Magic.stopping(mc.player);

            g.pose().pushPose();
            g.pose().translate(x + SLOT / 2f, slotY + SLOT / 2f - (active ? 2 : 0), 0);
            float scale = 1 + ready * 0.2f - press * 0.12f;
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-SLOT / 2f, -SLOT / 2f, 0);
            slot(g, 0, 0, SLOT, a, left, active);
            g.pose().translate(0, 0, 200);
            if (ready > 0) g.fill(1, 1, SLOT - 1, SLOT - 1, (int) (ready * 140) << 24 | 0xFFFFFF);
            if (left > 0) {
                String text = left >= 100 ? String.valueOf(left / 20) : String.format("%.1f", left / 20f);
                g.drawCenteredString(font, text, SLOT / 2, SLOT / 2 - 4, 0xFFFFFF);
            }
            keyCap(g, font, name(ClientSetup.KEYS[slot]));
            if (a == Ability.BARRIER) {
                small(g, font, String.valueOf(ClientData.myBarriers), SLOT - 6, SLOT - 8, 0xFFFF55);
            }
            g.pose().popPose();
            x += STEP;
        }

        // guide panel above the slots: mask on top, suit underneath
        boolean suited = Power.suited(mc.player);
        boolean iron = hero == Hero.IRONMAN, groot = hero == Hero.GROOT;
        boolean hasMask = hero != Hero.DOCTOR_STRANGE && !groot;
        if (hero == Hero.HULK) { // the anger meter takes the guide panel's place
            angerBar(g, font, left0, width - 4, slotY - 5, suited, time);
            g.pose().popPose();
            ring(g, font, width, height);
            return;
        }
        String suit = "[" + name(ClientSetup.SUIT) + "] " + (groot ? suited ? "Back to yourself" : "Become Groot" : iron ? suited ? "Send suit away" : "Call suit"
                : suited ? "Take off suit" : "Put on suit");
        String mask = "[" + name(ClientSetup.MASK) + "] " + (iron
                ? Power.masked(mc.player) ? "Open faceplate" : "Close faceplate"
                : Power.masked(mc.player) ? "Take off mask" : "Put on mask");
        int bottom = slotY - 5, top = bottom - (suited && hasMask ? 21 : 12);
        g.fill(left0, top - 1, width - 4, bottom + 1, 0xE02A0E4A);
        g.fill(left0 + 1, top, width - 5, bottom, 0xD8100818);
        if (suited && hasMask) small(g, font, mask, left0 + 4, top + 3, GRAY_BLUE);
        small(g, font, suit, left0 + 4, bottom - 9, GRAY_PURPLE);
        g.pose().popPose();

        ring(g, font, width, height);
        float[] pieces = iron ? IronClient.pieces(mc.player, partialTick) : null;
        if (pieces != null && !suited && ClientData.act(mc.player).type() == Abilities.ANIM_SUIT_UP) {
            int on = 0;
            for (float p : pieces) if (p >= 1) on++;
            String text = "Suit assembling " + on + "/6";
            g.drawCenteredString(font, text, width / 2, height / 2 + 30, 0x9FE0FF);
            for (int i = 0; i < 6; i++) {
                g.fill(width / 2 - 36 + i * 12, height / 2 + 42, width / 2 - 26 + i * 12, height / 2 + 45,
                        pieces[i] >= 1 ? 0xFF6FD0FF : 0xFF33414C);
            }
        }
    }

    private static void angerBar(GuiGraphics g, Font font, int left, int right, int bottom, boolean big, float time) {
        int top = bottom - 16;
        g.fill(left, top - 1, right, bottom + 1, 0xE02A0E4A);
        g.fill(left + 1, top, right - 1, bottom, 0xD8100818);
        small(g, font, big ? "HULK" : "ANGER " + (ClientData.anger + 9) / 10 + "%", left + 4, top + 2, big ? 0x7CFF6A : 0xFFB0A0);
        int from = left + 4, to = right - 4;
        g.fill(from, bottom - 6, to, bottom - 2, 0xFF303030);
        long now = net.minecraft.Util.getMillis();
        float step = Math.min(1, (now - ClientData.angerDrawn) / 90f);
        ClientData.angerDrawn = now;
        ClientData.angerShown += (Math.min(1000, ClientData.anger) - ClientData.angerShown) * step;
        boolean hot = big || ClientData.anger >= 700;
        int colour = big ? 0xFF4CD03C : 0xFFE0481C;
        g.pose().pushPose(); // drawn sixteen times finer than a gui pixel
        g.pose().translate(from, 0, 0);
        g.pose().scale(1 / 16f, 1, 1);
        int fill = Math.round((to - from) * 16 * ClientData.angerShown / 1000);
        g.fill(0, bottom - 6, fill, bottom - 2, colour);
        if (hot && Math.sin(time * 0.4) > 0) g.fill(0, bottom - 6, fill, bottom - 5, 0xFFFFE0A0);
        g.pose().popPose();
    }

    private static void small(GuiGraphics g, Font font, String text, float x, float y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, text, 0, 0, colour);
        g.pose().popPose();
    }

    /** A key and a word under the crosshair, when there is a cocoon to lead or let go. */
    private static void leadPrompt(GuiGraphics g, Font font, int width, int height) {
        String label = ClientEvents.leadPrompt;
        if (label == null || Minecraft.getInstance().screen != null) return;
        String key = ClientSetup.LEAD.getTranslatedKeyMessage().getString().toUpperCase(java.util.Locale.ROOT);
        int cap = Math.max(13, font.width(key) + 6);
        int w = cap + font.width(label) + 13;
        int x = (width - w) / 2, y = height / 2 + 26;
        g.fill(x, y, x + w, y + 19, 0xC0101014);
        g.fill(x + 3, y + 3, x + 3 + cap, y + 16, 0xFFB0B0B0);
        g.fill(x + 4, y + 4, x + 2 + cap, y + 15, 0xFF303030);
        g.drawString(font, key, x + 3 + (cap - font.width(key) + 1) / 2, y + 6, 0xFFFFFF);
        g.drawString(font, label, x + cap + 8, y + 6, 0xFFFFFF);
    }

    /** The little key box on the top left corner of a slot. */
    private static void keyCap(GuiGraphics g, Font font, String key) {
        int w = Math.max(9, Mth.ceil(font.width(key) * 0.75f) + 4);
        g.fill(-2, -3, -2 + w, 6, 0xFFB0B0B0);
        g.fill(-1, -2, -3 + w, 5, 0xFF303030);
        small(g, font, key, -2 + (w - font.width(key) * 0.75f) / 2 + 0.5f, -1.5f, 0xFFFFFF);
    }

    /** A dark slot with a raised outline, like the hotbar. */
    private static void box(GuiGraphics g, int x, int y, int size, int outline) {
        g.fill(x, y, x + size, y + size, 0xFF000000);
        g.fill(x + 1, y + 1, x + size - 1, y + size - 1, outline);
        g.fill(x + 2, y + 2, x + size - 2, y + size - 2, 0xF04A4E55);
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

    private static String name(KeyMapping key) {
        return key.getTranslatedKeyMessage().getString();
    }

    public static void slot(GuiGraphics g, int x, int y, int size, Ability a, int left, boolean active) {
        box(g, x, y, size, active ? 0xFFFFFF55 : left > 0 ? 0xFF555555 : 0xFF9A9A9A);
        int icon = size >= 26 ? 20 : 16;
        McGui.icon(g, a.icon, x + (size - icon) / 2, y + (size - icon) / 2, icon);
        if (left > 0) { // grey shutter draining downwards
            int shut = Mth.ceil((size - 4) * Math.min(1f, left / (float) a.cooldown));
            g.pose().pushPose();
            g.pose().translate(0, 0, 180);
            g.fill(x + 2, y + size - 2 - shut, x + size - 2, y + size - 2, 0xB0101010);
            g.pose().popPose();
        }
    }
}
