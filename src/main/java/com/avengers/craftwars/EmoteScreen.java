package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Emote wheel: three big slots around the middle. Point at one and click. */
public class EmoteScreen extends Screen {
    private final long opened = System.currentTimeMillis();

    public EmoteScreen() {
        super(Component.literal("Emotes"));
    }

    private int picked(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        if (dx * dx + dy * dy < 18 * 18) return -1;
        double angle = Math.toDegrees(Math.atan2(dx, -dy)); // 0 is straight up
        return (int) Math.floor(((angle + 60 + 360) % 360) / 120);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int choice = picked(mx, my);
        onClose();
        if (choice >= 0) Emotes.start(choice + 1);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (ClientSetup.EMOTE.matches(key, scan)) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float open = Math.min(1, (System.currentTimeMillis() - opened) / 150f);
        int choice = picked(mouseX, mouseY);
        g.fill(0, 0, width, height, 0x60000000);
        for (int i = 0; i < 3; i++) {
            double a = Math.toRadians(i * 120);
            int cx = width / 2 + (int) (Math.sin(a) * 96 * open);
            int cy = height / 2 - (int) (Math.cos(a) * 76 * open);
            boolean on = i == choice;
            int half = on ? 38 : 35;
            McGui.slot(g, cx - half, cy - half, half * 2, on ? 0xFFD32030 : 0xFF000000);
            McGui.icon(g, Emotes.ICONS[i], cx - 32, cy - 32, 64);
            g.drawCenteredString(font, Emotes.NAMES[i], cx, cy + half + 4, on ? 0xFFFF55 : 0xFFFFFF);
        }
        McGui.icon(g, "cocoon", width / 2 - 12, height / 2 - 12, 24);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
