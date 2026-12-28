package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

/** Opened from the ability menu (H) or from Mods, then Config. */
public class SettingsScreen extends Screen {
    private final Screen back;

    public SettingsScreen(Screen back) {
        super(Component.literal("Avengers Craftwars Settings"));
        this.back = back;
    }

    @Override
    protected void init() {
        toggle(height / 2 - 34, "Camera rolling (flips)", Settings.CAMERA_ROLL);
        toggle(height / 2 - 8, "Camera lean (swing and climb)", Settings.CAMERA_TILT);
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 - 50, height / 2 + 34, 100, 20).build());
    }

    private void toggle(int y, String label, ForgeConfigSpec.BooleanValue value) {
        addRenderableWidget(Button.builder(text(label, value), b -> {
            value.set(!value.get());
            value.save();
            b.setMessage(text(label, value));
        }).bounds(width / 2 - 110, y, 220, 20).build());
    }

    private static Component text(String label, ForgeConfigSpec.BooleanValue value) {
        return Component.literal(label + ": " + (value.get() ? "ON" : "OFF"));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(back);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 56, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
