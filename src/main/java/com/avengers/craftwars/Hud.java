package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Four ability tiles with icons, keys, cooldown shutters and a "ready" flash. */
public class Hud implements IGuiOverlay {
    private final int[] readySince = new int[Ability.values().length];
    private final boolean[] wasCooling = new boolean[Ability.values().length];

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || !Power.has(mc.player)) return;
        Font font = mc.font;
        int x = width - 36;
        int y = height / 2 - 70;
        for (Ability ability : Ability.values()) {
            int i = ability.ordinal();
            int left = ClientData.COOLDOWN[i];
            if (left > 0) wasCooling[i] = true;
            else if (wasCooling[i]) {
                wasCooling[i] = false;
                readySince[i] = ClientData.ticks;
            }
            boolean flash = left <= 0 && ClientData.ticks - readySince[i] < 8;
            tile(g, x, y, ability, flash ? 0xFFFFFFFF : left > 0 ? 0xFF555566 : 0xFFD32030);
            if (left > 0) {
                int shut = Mth.ceil(28f * Math.min(1f, left / (float) ability.cooldown));
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.fill(x + 2, y + 30 - shut, x + 30, y + 30, 0xC0000000);
                g.drawCenteredString(font, left >= 200 ? String.valueOf(left / 20)
                        : String.format("%.1f", left / 20f), x + 16, y + 12, 0xFFFFFF);
                g.pose().popPose();
            }
            String key = ClientSetup.KEYS[i].getTranslatedKeyMessage().getString();
            g.drawString(font, key, x - font.width(key) - 4, y + 7, 0xFFFFFF);
            String name = ability == Ability.BARRIER
                    ? ability.title + " " + ClientData.barriers.size() : ability.title;
            g.drawString(font, name, x - font.width(name) - 4, y + 18, 0xB8C4FF);
            y += 36;
        }
    }

    public static void tile(GuiGraphics g, int x, int y, Ability ability, int border) {
        g.fill(x, y, x + 32, y + 32, border);
        g.fillGradient(x + 2, y + 2, x + 30, y + 30, 0xFF24366E, 0xFF0C1024);
        ResourceLocation icon = new ResourceLocation(CraftwarsMod.ID, "textures/gui/" + ability.icon + ".png");
        g.blit(icon, x + 4, y + 4, 24, 24, 0f, 0f, 16, 16, 16, 16);
    }
}
