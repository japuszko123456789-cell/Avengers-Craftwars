package com.thormod.client;

import com.thormod.config.ThorConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** Opened from Mods > Thor: God of Thunder > Config. */
public class SettingsScreen extends Screen {
    private final Screen parent;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("screen.thormod.settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int x = width / 2 - 120, y = height / 2 - 40;
        addRenderableWidget(new PartSlider(x, y, 240));
        addRenderableWidget(Button.builder(effectsLabel(), button -> {
            ThorConfig.SCREEN_EFFECTS.set(!ThorConfig.SCREEN_EFFECTS.get());
            button.setMessage(effectsLabel());
        }).bounds(x, y + 26, 240, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(x + 60, y + 64, 120, 20).build());
    }

    private static Component effectsLabel() {
        return Component.translatable("screen.thormod.effects").append(": ")
                .append(ThorConfig.SCREEN_EFFECTS.get() ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, height / 2 - 70, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public void onClose() {
        ThorConfig.CLIENT_SPEC.save();
        minecraft.setScreen(parent);
    }

    private static final class PartSlider extends AbstractSliderButton {
        private PartSlider(int x, int y, int width) {
            super(x, y, width, 20, CommonComponents.EMPTY,
                    ThorConfig.PART_SECONDS.get() / (double) ThorConfig.NEVER);
            updateMessage();
        }

        private int seconds() {
            return (int) Math.round(value * ThorConfig.NEVER);
        }

        @Override
        protected void updateMessage() {
            int s = seconds();
            String text = s == 0 ? "Off" : s >= ThorConfig.NEVER ? "Never" : "after " + s + "s";
            setMessage(Component.translatable("screen.thormod.parts").append(": " + text));
        }

        @Override
        protected void applyValue() {
            ThorConfig.PART_SECONDS.set(seconds());
        }
    }
}
