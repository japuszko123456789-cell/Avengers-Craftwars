package com.avengers.craftwars;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Vanilla inventory look: grey bevelled panels and sunken slots. */
public final class McGui {
    public static void panel(GuiGraphics g, int x0, int y0, int x1, int y1) {
        g.fill(x0 + 1, y0 - 1, x1 - 1, y1 + 1, 0xFF000000);
        g.fill(x0 - 1, y0 + 1, x1 + 1, y1 - 1, 0xFF000000);
        g.fill(x0, y0, x1, y1, 0xFFC6C6C6);
        g.fill(x0, y0, x1 - 2, y0 + 2, 0xFFFFFFFF);
        g.fill(x0, y0, x0 + 2, y1 - 2, 0xFFFFFFFF);
        g.fill(x0 + 2, y1 - 2, x1, y1, 0xFF555555);
        g.fill(x1 - 2, y0 + 2, x1, y1, 0xFF555555);
    }

    public static void slot(GuiGraphics g, int x, int y, int size, int outline) {
        g.fill(x - 1, y - 1, x + size + 1, y + size + 1, outline);
        g.fill(x, y, x + size, y + size, 0xFF8B8B8B);
        g.fill(x, y, x + size - 2, y + 2, 0xFF373737);
        g.fill(x, y, x + 2, y + size - 2, 0xFF373737);
        g.fill(x + 2, y + size - 2, x + size, y + size, 0xFFFFFFFF);
        g.fill(x + size - 2, y + 2, x + size, y + size, 0xFFFFFFFF);
    }

    public static void icon(GuiGraphics g, String name, int x, int y, int size) {
        ResourceLocation tex = new ResourceLocation(CraftwarsMod.ID, "textures/gui/" + name + ".png");
        g.blit(tex, x, y, size, size, 0f, 0f, 32, 32, 32, 32);
    }
}
