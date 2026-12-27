package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Four ability boxes on the right side of the screen, with cooldowns. */
public class Hud implements IGuiOverlay {
    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || !Power.has(mc.player)) return;
        Font font = mc.font;
        int x = width - 96;
        int y = height / 2 - 50;
        for (Ability ability : Ability.values()) {
            int i = ability.ordinal();
            int left = ClientEvents.COOLDOWN[i];
            g.fill(x, y, x + 92, y + 22, 0xA0101020);
            g.fill(x, y, x + 2, y + 22, ability.type.equals("Fight") ? 0xFFD32030 : 0xFF2050C0);
            g.drawString(font, ability.title, x + 6, y + 3, 0xFFFFFF);
            String state = left > 0 ? String.format("%.1fs", left / 20f) : "Ready";
            g.drawString(font, ClientSetup.KEYS[i].getTranslatedKeyMessage().getString() + "  " + state,
                    x + 6, y + 13, left > 0 ? 0xAAAAAA : 0x66FF66);
            if (left > 0) {
                g.fill(x + 2, y + 21, x + 2 + 90 * left / ability.cooldown, y + 22, 0xFFFFFFFF);
            }
            y += 25;
        }
    }
}
