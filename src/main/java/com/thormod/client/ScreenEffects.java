package com.thormod.client;

import com.thormod.ThorMod;
import com.thormod.config.ThorConfig;
import com.thormod.registry.ModRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** What the status effects look like: swaying for dizziness, a shader for blurred vision. */
@Mod.EventBusSubscriber(modid = ThorMod.ID, value = Dist.CLIENT)
public final class ScreenEffects {
    private static final ResourceLocation BLUR = ThorMod.id("shaders/post/blur.json");

    private static boolean broken;

    private static boolean ours(Minecraft mc) {
        var chain = mc.gameRenderer.currentEffect();
        return chain != null && chain.getName().equals(BLUR.toString());
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        var effect = mc.player.getEffect(ModRegistry.BLURRED.get());
        // flickers out over the last second, like eyes clearing
        boolean want = ThorConfig.SCREEN_EFFECTS.get() && effect != null
                && (effect.getDuration() > 20 || effect.getDuration() % 6 < 3);
        if (want && !broken && mc.gameRenderer.currentEffect() == null) {
            mc.gameRenderer.loadEffect(BLUR);
            broken = mc.gameRenderer.currentEffect() == null;
        }
        else if (!want && ours(mc)) mc.gameRenderer.shutdownEffect();
    }

    @SubscribeEvent
    public static void onCamera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !ThorConfig.SCREEN_EFFECTS.get() || !mc.player.hasEffect(ModRegistry.DIZZY.get())) {
            return;
        }
        double t = ClientState.ticks + event.getPartialTick();
        event.setRoll(event.getRoll() + Mth.sin((float) t * 0.09F) * 9);
        event.setYaw(event.getYaw() + Mth.sin((float) t * 0.057F) * 5);
        event.setPitch(event.getPitch() + Mth.sin((float) t * 0.073F) * 3.5F);
    }
}
