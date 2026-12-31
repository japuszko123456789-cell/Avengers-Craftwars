package com.avengers.craftwars;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.HashMap;
import java.util.Map;

/** The texture a hero is drawn with, where that depends on the player's own skin. */
final class Skins {
    private static final Map<ResourceLocation, ResourceLocation> STRANGE = new HashMap<>();

    static ResourceLocation suit(AbstractClientPlayer player) {
        Hero hero = Power.hero(player);
        if (hero == Hero.DOCTOR_STRANGE) return STRANGE.computeIfAbsent(player.getSkinTextureLocation(),
                skin -> dressed(skin, "slim".equals(player.getModelName())));
        return hero.suit;
    }

    /**
     * His suit with your own hands painted into its see-through spots, as one texture: nothing is
     * drawn underneath, so nothing can poke through.
     */
    private static ResourceLocation dressed(ResourceLocation skin, boolean slim) {
        ResourceLocation suit = Hero.DOCTOR_STRANGE.suit;
        var minecraft = Minecraft.getInstance();
        try (var in = minecraft.getResourceManager().getResourceOrThrow(suit).open();
             NativeImage own = download(skin)) {
            NativeImage image = NativeImage.read(in);
            // right arm, then left arm: the four sides and the two ends
            for (int[] arm : new int[][]{{40, 16}, {32, 48}}) {
                int u = arm[0], v = arm[1], w = slim ? 3 : 4;
                int[][] faces = { // where on the suit (x, width, y, height), where on the skin (x, width)
                        {u + 4, 4, v, 4, u + 4, w}, {u + 8, 4, v, 4, u + 4 + w, w},
                        {u, 4, v + 4, 12, u, 4}, {u + 4, 4, v + 4, 12, u + 4, w},
                        {u + 8, 4, v + 4, 12, u + 4 + w, 4}, {u + 12, 4, v + 4, 12, u + 8 + w, w}};
                for (int[] f : faces) {
                    for (int x = 0; x < f[1]; x++) {
                        for (int y = 0; y < f[3]; y++) {
                            if ((image.getPixelRGBA(f[0] + x, f[2] + y) >>> 24) > 25) continue;
                            int sx = f[4] + x * f[5] / f[1], sy = f[2] + y;
                            int scale = own.getWidth() / 64;
                            image.setPixelRGBA(f[0] + x, f[2] + y, own.getPixelRGBA(sx * scale, sy * scale));
                        }
                    }
                }
            }
            return minecraft.getTextureManager().register("strange_suit", new DynamicTexture(image));
        } catch (Exception e) {
            com.mojang.logging.LogUtils.getLogger().error("Could not put your hands on the suit", e);
            return suit;
        }
    }

    /** Reads a skin back from the graphics card, wherever it came from. */
    private static NativeImage download(ResourceLocation skin) {
        RenderSystem.bindTexture(Minecraft.getInstance().getTextureManager().getTexture(skin).getId());
        int width = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH);
        int height = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        NativeImage image = new NativeImage(width, height, false);
        image.downloadTexture(0, false);
        return image;
    }
}
