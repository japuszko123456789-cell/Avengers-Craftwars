package com.thormod.client;

import com.thormod.deadpool.Injury;
import com.thormod.deadpool.Injury.Parts;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;

/**
 * Healing factor HUD: a body scanner showing what is missing, a heartbeat trace and a slanted,
 * segmented health bar that turns into the regeneration bar.
 */
public final class DeadpoolHud {
    private static final int BAR = 118;

    public static void render(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.options.renderDebug || mc.player.isSpectator()) return;
        DeadpoolClient.State s = DeadpoolClient.get(mc.player.getId());
        if (!s.powers) return;

        Font font = mc.font;
        float now = ClientState.ticks + partial;
        Injury kind = s.injury;
        boolean hurt = kind != Injury.NONE;
        float progress = hurt ? s.progress(partial) : 1;
        float health = Mth.clamp(mc.player.getHealth() / mc.player.getMaxHealth(), 0, 1);

        if (kind != Injury.NONE || s.arrowed()) { // pulsing red edges
            int alpha = (int) (60 + 35 * Mth.sin(now * 0.25F)) << 24;
            g.fillGradient(0, 0, width, 34, alpha | 0x8A0010, 0x008A0010);
            g.fillGradient(0, height - 34, width, height, 0x008A0010, alpha | 0x8A0010);
        }

        int x = 6, y = 6;
        // slanted backing plate
        for (int row = 0; row < 46; row++) {
            int w = 176 - row / 2;
            g.fill(x, y + row, x + w, y + row + 1, row < 2 ? 0xFFE0202C : 0xD8140507);
            g.fill(x + w, y + row, x + w + 2, y + row + 1, 0xFFE0202C);
        }
        g.fill(x, y, x + 2, y + 46, 0xFFFF4450);

        figure(g, x + 9, y + 6, kind, progress, now);

        int left = x + 40;
        g.drawString(font, "HEALING FACTOR", left, y + 6, 0xFFFFE8E8, true);
        heartbeat(g, left, y + 21, BAR, now, hurt, health);

        // segmented bar: health normally, regeneration while maimed
        float fill = hurt ? progress : health;
        int segments = 16;
        for (int i = 0; i < segments; i++) {
            float amount = Mth.clamp(fill * segments - i, 0, 1);
            int sx = left + i * 7;
            for (int row = 0; row < 8; row++) {
                int slant = (7 - row) / 2;
                g.fill(sx + slant, y + 28 + row, sx + slant + 6, y + 29 + row, 0xFF2C0B0F);
                if (amount <= 0) continue;
                int color = row < 2 ? 0xFFFF8A8A : row < 5 ? 0xFFE52030 : 0xFF8E0A14;
                if (hurt && amount < 1) color = 0xFFFFFFFF; // the segment being rebuilt
                g.fill(sx + slant, y + 28 + row, sx + slant + Math.max(1, (int) (6 * amount)), y + 29 + row, color);
            }
        }
        // a glint sweeping along the filled part
        int glint = (int) (now * 2.5F) % 160;
        if (glint < (int) (fill * segments) * 7) g.fill(left + glint, y + 29, left + glint + 2, y + 35, 0x70FFFFFF);

        Component status;
        if (hurt) {
            status = Component.translatable("hud.thormod.regrowing",
                    Component.translatable("hud.thormod.part." + kind.key()), s.secondsLeft());
        } else {
            status = Component.literal(s.arrowed() ? "ARROW IN THE HEAD" : "MAXIMUM EFFORT");
        }
        g.pose().pushPose();
        g.pose().translate(left, y + 38, 0);
        float fit = Math.min(0.8F, 126F / font.width(status));
        g.pose().scale(fit, fit, 1);
        g.drawString(font, status, 0, 0, hurt ? 0xFFFFB0B0 : 0xFFFF6A72, false);
        g.pose().popPose();
    }

    /** Little body scanner. Missing parts blink and fill back up as they regrow. */
    private static void figure(GuiGraphics g, int x, int y, Injury kind, float progress, float now) {
        g.fill(x - 3, y - 2, x + 25, y + 36, 0xFF26080C);
        float grown = Injury.growth(progress);
        part(g, x + 7, y, 8, 8, kind, Parts.HEAD, grown, now);
        part(g, x + 6, y + 9, 10, 12, kind, 0, grown, now);
        part(g, x + 1, y + 9, 4, 12, kind, Parts.RIGHT_ARM, grown, now);
        part(g, x + 17, y + 9, 4, 12, kind, Parts.LEFT_ARM, grown, now);
        part(g, x + 6, y + 22, 4, 12, kind, Parts.RIGHT_LEG, grown, now);
        part(g, x + 12, y + 22, 4, 12, kind, Parts.LEFT_LEG, grown, now);
        int scan = (int) (now * 0.7F) % 36;
        g.fill(x - 3, y - 2 + scan, x + 25, y - 1 + scan, 0x50FF6060);
    }

    private static void part(GuiGraphics g, int x, int y, int w, int h, Injury kind, int bit, float grown, float now) {
        boolean lost = bit != 0 && kind.lost(bit);
        if (!lost) {
            int color = bit == 0 && kind != Injury.NONE && kind.parts == 0 && now % 10 < 5 ? 0xFFFF9090 : 0xFFD0202C;
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        g.fill(x, y, x + w, y + h, now % 12 < 6 ? 0xFF5A1018 : 0xFF3A0A10);
        g.fill(x, y, x + w, y + (int) (h * grown), 0xFFFF9C9C);
    }

    private static void heartbeat(GuiGraphics g, int x, int y, int length, float now, boolean hurt, float health) {
        float speed = hurt ? 2.6F : 1.2F + (1 - health) * 1.4F;
        int previous = y;
        for (int i = 0; i < length; i++) {
            float phase = ((i - now * speed) % 42 + 42) % 42;
            int dy = phase < 3 ? -2 : phase < 5 ? 3 : phase < 8 ? -6 : phase < 10 ? 4 : 0;
            int next = y + dy;
            int alpha = 80 + (int) (175F * i / length);
            g.fill(x + i, Math.min(previous, next), x + i + 1, Math.max(previous, next) + 1,
                    alpha << 24 | 0xFF4A55);
            previous = next;
        }
    }
}
