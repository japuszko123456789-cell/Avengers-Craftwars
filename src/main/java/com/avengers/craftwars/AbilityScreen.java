package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.util.Mth;

public class AbilityScreen extends Screen {
    private Button mask, suit;
    private final long opened = System.currentTimeMillis();
    private final float[] hover = new float[Ability.values().length];
    private int selected;

    public AbilityScreen() {
        super(Component.literal("S P I D E R - M A N"));
    }

    @Override
    protected void init() {
        int y = height / 2 + 74;
        mask = addRenderableWidget(Button.builder(Component.empty(),
                b -> Network.send(new Network.Toggle(Power.MASK_OFF))).bounds(width / 2 - 170, y, 100, 20).build());
        suit = addRenderableWidget(Button.builder(Component.empty(),
                b -> Network.send(new Network.Toggle(Power.SUIT_OFF))).bounds(width / 2 - 66, y, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 + 70, y, 100, 20).build());
    }

    private float time() {
        return (System.currentTimeMillis() - opened) / 1000f;
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0, 1) - 1;
        return 1 + 2.7f * t * t * t + 1.7f * t * t; // slight overshoot
    }

    private int cardAt(double mx, double my) {
        int x = width / 2 - 64, y = height / 2 - 74;
        for (int i = 0; i < 4; i++) {
            if (mx >= x && mx < x + 234 && my >= y + i * 28 && my < y + i * 28 + 26) return i;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int card = cardAt(mx, my);
        if (card >= 0) {
            selected = card;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        float time = time();
        boolean powered = minecraft.player != null && Power.has(minecraft.player);
        mask.active = suit.active = powered;
        int flags = powered ? Power.flags(minecraft.player) : 0;
        mask.setMessage(Component.literal((flags & Power.MASK_OFF) != 0 ? "Put mask on" : "Remove mask"));
        suit.setMessage(Component.literal((flags & Power.SUIT_OFF) != 0 ? "Wear suit" : "Take off suit"));

        int left = width / 2 - 176, top = height / 2 - 106, right = width / 2 + 176, bottom = height / 2 + 100;
        float open = ease(time / 0.35f);
        int half = (int) (176 * open), tall = (int) (103 * open);
        int cx = width / 2, cy = height / 2 - 3;
        g.fill(cx - half - 2, cy - tall - 2, cx + half + 2, cy + tall + 2, 0xFFD32030);
        g.fillGradient(cx - half, cy - tall, cx + half, cy + tall, 0xF4172253, 0xF407091A);
        if (time < 0.3f) return;

        // drifting silk threads
        g.enableScissor(left, top, right, bottom);
        for (int i = 0; i < 9; i++) {
            int x = left + (int) ((i * 47 + time * (6 + i % 3 * 4)) % 352);
            g.vLine(x, top, bottom, 0x18FFFFFF);
            int y = top + (int) ((i * 29 + time * (4 + i % 4 * 3)) % 206);
            g.hLine(left, right, y, 0x10FFFFFF);
        }
        g.disableScissor();

        g.drawCenteredString(font, title, width / 2, top + 7, 0xFF4050);
        g.drawCenteredString(font, powered ? "Powers active" : "Use the syringe to get powers",
                width / 2, top + 19, powered ? 0x66FF88 : 0xAAAAAA);

        // live preview of your hero
        int px = width / 2 - 122;
        g.fill(px - 46, top + 32, px + 46, bottom - 30, 0x60000000);
        g.fill(px - 46, bottom - 31, px + 46, bottom - 30, 0xFFD32030);
        if (minecraft.player != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, bottom - 40, 56,
                    px - mouseX, bottom - 130 - mouseY, minecraft.player);
        }

        int over = cardAt(mouseX, mouseY);
        for (Ability a : Ability.values()) {
            int i = a.ordinal();
            hover[i] += ((i == over || i == selected ? 1 : 0) - hover[i]) * 0.2f;
            float in = ease((time - 0.3f - i * 0.07f) / 0.35f);
            int x = width / 2 - 64 + (int) ((1 - in) * 250) - (int) (hover[i] * 4);
            int y = height / 2 - 74 + i * 28;
            if (time < 0.3f + i * 0.07f) continue;
            int cool = ClientData.COOLDOWN[i];
            g.fill(x, y, x + 234, y + 26, i == selected ? 0x50FF3040 : 0x28FFFFFF);
            g.fill(x, y, x + 2 + (int) (hover[i] * 3), y + 26, 0xFFD32030);
            g.pose().pushPose();
            g.pose().translate(x + 7, y - 1, 0);
            Hud.tile(g, 0, 0, a, cool, time * 20);
            g.pose().popPose();
            g.drawString(font, a.title, x + 42, y + 5, 0xFFFFFF);
            String key = "[" + ClientSetup.KEYS[i].getTranslatedKeyMessage().getString() + "]";
            g.drawString(font, key, x + 140, y + 5, 0xFFDD66);
            String state = cool > 0 ? (cool + 19) / 20 + "s" : "READY";
            g.drawString(font, state, x + 228 - font.width(state), y + 5, cool > 0 ? 0xFFAA55 : 0x66FF88);
            int fill = (int) (186 * (1 - Math.min(1f, cool / (float) a.cooldown)));
            g.fill(x + 42, y + 18, x + 228, y + 22, 0x70000000);
            g.fill(x + 42, y + 18, x + 42 + fill, y + 22, cool > 0 ? 0xFFFFAA33 : 0xFF33DD77);
            if (cool <= 0) { // shine running along a full bar
                int s = x + 42 + (int) ((time * 90 + i * 40) % 180);
                g.fill(s, y + 18, s + 6, y + 22, 0xA0FFFFFF);
            }
        }
        g.drawCenteredString(font, Ability.values()[selected].description, width / 2 + 53, height / 2 + 45, 0xC8D2FF);
        g.drawCenteredString(font, "Swing: Space reels in, walls turn you sideways", width / 2 + 53, height / 2 + 58, 0x8899CC);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
