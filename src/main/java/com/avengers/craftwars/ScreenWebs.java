package com.avengers.craftwars;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** Webs over the screen (also when spectating a webbed creature) and the spidey sense flash. */
public class ScreenWebs implements IGuiOverlay {
    private static ResourceLocation tex(String name) {
        return new ResourceLocation(CraftwarsMod.ID, "textures/gui/" + name + ".png");
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partialTick, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        ClientData.Web web = ClientData.web(mc.getCameraEntity());
        if (web != null) {
            float t = ClientData.ticks - web.start() + partialTick;
            float pop = 1 + Math.max(0, 1 - t / 5f) * 0.5f;                    // splat in
            float alpha = Mth.clamp((web.until() - ClientData.ticks - partialTick) / 20f, 0, 1);
            if (web.cocoon()) {
                g.fill(0, 0, width, height, (int) (alpha * 110) << 24 | 0xD8DCE6);
                draw(g, tex("cocooned"), 512, width, height, pop * 1.04f, alpha);
                String left = "COCOONED  " + Mth.ceil((web.until() - ClientData.ticks) / 20f) + "s";
                g.drawCenteredString(mc.font, left, width / 2, height / 2 - 20, 0xFF5050);
            } else {
                draw(g, tex("webbed"), 512, width, height, pop, alpha);
            }
        }
        if (ClientData.senseTicks > 0) {
            float left = (ClientData.senseTicks - partialTick) / 25f;
            float pulse = 1.08f + Mth.sin((ClientData.ticks + partialTick) * 1.3f) * 0.06f;
            draw(g, tex("sense"), 256, width, height, pulse, Mth.clamp(left * 1.5f, 0, 1));
        }
    }

    private static void draw(GuiGraphics g, ResourceLocation tex, int size, int width, int height,
                             float scale, float alpha) {
        int w = (int) (width * scale), h = (int) (height * scale);
        RenderSystem.enableBlend();
        g.setColor(1, 1, 1, alpha);
        g.blit(tex, (width - w) / 2, (height - h) / 2, w, h, 0f, 0f, size, size, size, size);
        g.setColor(1, 1, 1, 1);
        RenderSystem.disableBlend();
    }
}
