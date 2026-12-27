package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class AbilityScreen extends Screen {
    public AbilityScreen() {
        super(Component.literal("Spider Abilities"));
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 - 50, height / 2 + 92, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int x = width / 2 - 140;
        int y = height / 2 - 100;
        g.drawCenteredString(font, title, width / 2, y, 0xFF4040);
        y += 16;
        for (Ability a : Ability.values()) {
            g.fill(x, y, x + 280, y + 36, 0xC0101020);
            g.fill(x, y, x + 3, y + 36, a.type.equals("Fight") ? 0xFFD32030 : 0xFF2050C0);
            String key = ClientSetup.KEYS[a.ordinal()].getTranslatedKeyMessage().getString();
            g.drawString(font, "[" + key + "] " + a.title + "  (" + a.type + ", " + a.cooldown / 20f + "s)",
                    x + 9, y + 6, 0xFFFFFF);
            g.drawString(font, a.description, x + 9, y + 21, 0xBBBBBB);
            y += 40;
        }
        g.drawCenteredString(font, "Walls: W/Space climb, Shift slide down, S let go", width / 2, y + 2, 0x99CCFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
