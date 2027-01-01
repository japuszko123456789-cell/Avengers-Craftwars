package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

public class AbilityScreen extends Screen {
    private Button mask, suit;
    private final long opened = System.currentTimeMillis();
    private final float[] hover = new float[Ability.values().length];
    private int selected;

    public AbilityScreen() {
        super(Component.literal("Abilities"));
    }

    private Hero hero() {
        return minecraft != null && minecraft.player != null && Power.has(minecraft.player)
                ? Power.hero(minecraft.player) : Hero.SPIDERMAN;
    }

    private Ability[] slots() {
        return hero() == Hero.HULK || hero() == Hero.GROOT ? hero().abilities // shown locked until he turns
                : hero().loadout(minecraft.player != null && Power.suited(minecraft.player));
    }

    @Override
    protected void init() {
        int y = height / 2 + 82, x = width / 2 - 170;
        mask = addRenderableWidget(Button.builder(Component.empty(),
                b -> Network.send(new Network.Toggle(Power.MASK_OFF))).bounds(x, y, 80, 20).build());
        suit = addRenderableWidget(Button.builder(Component.empty(),
                b -> Network.send(new Network.Toggle(Power.SUIT_OFF))).bounds(x + 84, y, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Settings"),
                b -> minecraft.setScreen(new SettingsScreen(this))).bounds(x + 168, y, 104, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose()).bounds(x + 276, y, 64, 20).build());
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0, 1) - 1;
        return 1 + 2.7f * t * t * t + 1.7f * t * t;
    }

    private int cardAt(double mx, double my) {
        int x = width / 2 - 64, y = height / 2 - 84;
        for (int i = 0; i < 4; i++) {
            if (mx >= x && mx < x + 234 && my >= y + i * 34 && my < y + i * 34 + 32) return i;
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int card = cardAt(mx, my);
        if (card >= 0 && slots()[card] != null) {
            selected = card;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.4f));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    private void label(GuiGraphics g, String text, int x, int y, int colour) {
        g.drawString(font, text, x, y, colour, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        float time = (System.currentTimeMillis() - opened) / 1000f;
        boolean powered = minecraft.player != null && Power.has(minecraft.player);
        mask.active = suit.active = powered;
        int flags = powered ? Power.flags(minecraft.player) : 0;
        boolean suitOff = (flags & Power.SUIT_OFF) != 0;
        mask.active = powered && !suitOff;
        boolean iron = hero() == Hero.IRONMAN, strange = hero() == Hero.DOCTOR_STRANGE;
        boolean hulk = hero() == Hero.HULK, groot = hero() == Hero.GROOT, locked = (hulk || groot) && suitOff;
        mask.visible = !strange && !hulk && !groot;
        suit.visible = !hulk;
        mask.setMessage(Component.literal(iron ? (flags & Power.MASK_OFF) != 0 ? "Close face" : "Open face"
                : (flags & Power.MASK_OFF) != 0 ? "Mask on" : "Mask off"));
        suit.setMessage(Component.literal(groot ? suitOff ? "Be Groot" : "Be yourself" : suitOff ? "Suit on" : "Suit off"));

        int left = width / 2 - 176, top = height / 2 - 110, bottom = height / 2 + 106;
        float open = ease(time / 0.3f);
        int cx = width / 2, cy = height / 2 - 3;
        McGui.panel(g, cx - (int) (176 * open), cy - (int) (110 * open), cx + (int) (176 * open), cy + (int) (110 * open));
        if (time < 0.25f) return;

        g.blit(new net.minecraft.resources.ResourceLocation(CraftwarsMod.ID, "textures/gui/hero_"
                + hero().suit.getPath().substring(hero().suit.getPath().lastIndexOf('/') + 1)),
                left + 8, top + 4, 24, 24, 0f, 0f, 45, 45, 45, 45);
        label(g, hero().title, left + 36, top + 8, 0x303030);
        label(g, powered ? "Powers active" : "Use the syringe to get powers", left + 36, top + 18,
                powered ? 0x1B6B22 : 0x707070);

        // black "window" with a live preview, like the inventory
        int px = width / 2 - 122;
        g.fill(px - 47, top + 33, px + 47, bottom - 31, 0xFFFFFFFF);
        g.fill(px - 47, top + 33, px + 45, bottom - 33, 0xFF373737);
        g.fill(px - 45, top + 35, px + 45, bottom - 33, 0xFF000000);
        if (minecraft.player != null) {
            InventoryScreen.renderEntityInInventoryFollowsMouse(g, px, bottom - 42, 56,
                    px - mouseX, bottom - 132 - mouseY, minecraft.player);
        }

        int over = cardAt(mouseX, mouseY);
        Ability[] slots = slots();
        if (slots[selected] == null) selected = 0;
        for (int i = 0; i < slots.length; i++) {
            Ability a = slots[i];
            hover[i] += ((i == over || i == selected ? 1 : 0) - hover[i]) * 0.2f;
            if (time < 0.25f + i * 0.06f) continue;
            float in = ease((time - 0.25f - i * 0.06f) / 0.3f);
            int x = width / 2 - 64 + (int) ((1 - in) * 250) - (int) (hover[i] * 4);
            int y = height / 2 - 84 + i * 34;
            if (a == null) {
                g.fill(x, y, x + 32, y + 32, 0xFF373737);
                g.fill(x + 34, y, x + 234, y + 30, 0xFF9A9A9A);
                label(g, "Empty slot", x + 40, y + 11, 0x555555);
                continue;
            }
            int cool = ClientData.COOLDOWN[a.ordinal()];
            Hud.slot(g, x, y, 32, a, cool, false);
            g.fill(x + 34, y, x + 234, y + 30, i == selected || i == over ? 0xFFDBDBDB : 0xFFB4B4B4);
            label(g, a.title, x + 40, y + 5, 0x202020);
            label(g, "[" + ClientSetup.KEYS[i].getTranslatedKeyMessage().getString() + "]", x + 140, y + 5, 0x7A1018);
            String state = locked ? "LOCKED" : cool > 0 ? (cool + 19) / 20 + "s" : "READY";
            label(g, state, x + 228 - font.width(state), y + 5, cool > 0 ? 0x8A4B00 : 0x1B6B22);
            int fill = (int) (188 * (1 - Math.min(1f, cool / (float) a.cooldown)));
            g.fill(x + 40, y + 19, x + 228, y + 24, 0xFF373737); // like the experience bar
            g.fill(x + 40, y + 19, x + 40 + fill, y + 24, cool > 0 ? 0xFFE0A030 : 0xFF6BD13C);
            for (int s = x + 50; s < x + 228; s += 10) g.fill(s, y + 19, s + 1, y + 24, 0x60000000);
        }
        String info = slots[selected].description;
        label(g, info, width / 2 + 53 - font.width(info) / 2, height / 2 + 55, 0x303030);
        String tip = groot ? "Slowly regrows health" : hulk ? "Get hurt to fill your anger" : strange ? "Portal: hit 4 keys as the ring closes"
                : iron ? "Flight: Space up, Shift down" : "Swing: scroll to change web length";
        label(g, tip, width / 2 + 53 - font.width(tip) / 2, height / 2 + 68, 0x606060);
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
