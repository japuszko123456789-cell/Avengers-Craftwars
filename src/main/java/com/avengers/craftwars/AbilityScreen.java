package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class AbilityScreen extends Screen {
    private Button mask, suit;

    public AbilityScreen() {
        super(Component.literal("SPIDER-MAN"));
    }

    @Override
    protected void init() {
        int y = height / 2 + 84;
        mask = addRenderableWidget(Button.builder(Component.empty(),
                b -> Network.send(new Network.Toggle(Power.MASK_OFF))).bounds(width / 2 - 150, y, 96, 20).build());
        suit = addRenderableWidget(Button.builder(Component.empty(),
                b -> Network.send(new Network.Toggle(Power.SUIT_OFF))).bounds(width / 2 - 48, y, 96, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 + 54, y, 96, 20).build());
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        boolean powered = minecraft.player != null && Power.has(minecraft.player);
        mask.active = suit.active = powered;
        if (powered) {
            int flags = Power.flags(minecraft.player);
            mask.setMessage(Component.literal((flags & Power.MASK_OFF) != 0 ? "Put mask on" : "Remove mask"));
            suit.setMessage(Component.literal((flags & Power.SUIT_OFF) != 0 ? "Wear suit" : "Take off suit"));
        } else {
            mask.setMessage(Component.literal("Mask"));
            suit.setMessage(Component.literal("Suit"));
        }
        int x = width / 2 - 160, y = height / 2 - 112;
        g.fill(x - 2, y - 2, x + 322, y + 190, 0xFFD32030);
        g.fillGradient(x, y, x + 320, y + 188, 0xF0141C44, 0xF0060810);
        // corner webs
        for (int i = 8; i <= 40; i += 8) {
            g.hLine(x, x + 40 - i, y + i, 0x50FFFFFF);
            g.vLine(x + i, y, y + 40 - i, 0x50FFFFFF);
            g.hLine(x + 280 + i, x + 319, y + i, 0x50FFFFFF);
            g.vLine(x + 320 - i, y, y + 40 - i, 0x50FFFFFF);
        }
        g.drawCenteredString(font, title, width / 2, y + 7, 0xFF4040);
        g.drawCenteredString(font, powered ? "Powers active" : "Use the syringe to get powers",
                width / 2, y + 17, powered ? 0x66FF66 : 0xAAAAAA);
        int row = y + 30;
        for (Ability a : Ability.values()) {
            int left = ClientData.COOLDOWN[a.ordinal()];
            boolean over = mouseX >= x + 6 && mouseX < x + 314 && mouseY >= row && mouseY < row + 36;
            g.fill(x + 6, row, x + 314, row + 36, over ? 0x40FFFFFF : 0x20FFFFFF);
            Hud.tile(g, x + 8, row + 2, a, left > 0 ? 0xFF555566 : 0xFFD32030);
            String key = ClientSetup.KEYS[a.ordinal()].getTranslatedKeyMessage().getString();
            g.drawString(font, a.title + "  [" + key + "]", x + 46, row + 3, 0xFFFFFF);
            String state = left > 0 ? String.format("%.0fs", Math.ceil(left / 20f)) : "READY";
            g.drawString(font, state, x + 308 - font.width(state), row + 3, left > 0 ? 0xFFAA55 : 0x66FF66);
            g.pose().pushPose();
            g.pose().translate(x + 46, row + 16, 0);
            g.pose().scale(0.85f, 0.85f, 1);
            g.drawString(font, a.description, 0, 0, 0xB8C4FF);
            g.pose().popPose();
            int fill = (int) (262 * (1 - Math.min(1f, left / (float) a.cooldown)));
            g.fill(x + 46, row + 29, x + 308, row + 32, 0x60000000);
            g.fill(x + 46, row + 29, x + 46 + fill, row + 32, left > 0 ? 0xFFFFAA33 : 0xFF33DD66);
            row += 39;
        }
        g.drawCenteredString(font, "Walls: W climb, Shift down, S let go.  Swing: Space reels in.",
                width / 2, height / 2 + 108, 0x99CCFF);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
