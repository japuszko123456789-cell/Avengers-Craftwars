package com.avengers.craftwars;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = CraftwarsMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    /** Same order as the Ability enum. */
    public static final KeyMapping[] KEYS = {
            key("swing", GLFW.GLFW_KEY_R),
            key("barrier", GLFW.GLFW_KEY_V),
            key("shot", GLFW.GLFW_KEY_G),
            key("web_cocoon", GLFW.GLFW_KEY_Z)
    };
    public static final KeyMapping MENU = key("menu", GLFW.GLFW_KEY_H);
    public static final KeyMapping MASK = key("toggle_mask", GLFW.GLFW_KEY_N);
    public static final KeyMapping SUIT = key("toggle_suit", GLFW.GLFW_KEY_M);
    public static final KeyMapping LEAD = key("lead", GLFW.GLFW_KEY_C);

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.avengerscraftwars." + name, InputConstants.Type.KEYSYM, code,
                "key.categories.avengerscraftwars");
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent event) {
        for (KeyMapping k : KEYS) event.register(k);
        event.register(MENU);
        event.register(MASK);
        event.register(SUIT);
        event.register(LEAD);
    }

    @SubscribeEvent
    public static void overlays(RegisterGuiOverlaysEvent event) {
        event.registerAboveAll("screen_webs", new ScreenWebs());
        event.registerAboveAll("jarvis", new JarvisHud());
        event.registerAboveAll("abilities", new Hud());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers event) {
        for (EntityType<?> type : ForgeRegistries.ENTITY_TYPES.getValues()) {
            if (type == EntityType.PLAYER || !DefaultAttributes.hasSupplier(type)) continue;
            try {
                Object renderer = event.getRenderer((EntityType) type);
                if (renderer instanceof LivingEntityRenderer living) living.addLayer(new CocoonLayer(living));
            } catch (ClassCastException ignored) {
                // a modded creature with an unusual renderer
            }
        }
        for (String skin : event.getSkins()) {
            PlayerRenderer renderer = event.getSkin(skin);
            if (renderer == null) continue;
            SuitLayer.wide = new PlayerModel<>(event.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            SuitLayer.slim = new PlayerModel<>(event.getEntityModels().bakeLayer(ModelLayers.PLAYER_SLIM), true);
            PoseLayer.addFirst(renderer);
            renderer.addLayer(new SuitLayer(renderer));
            renderer.addLayer(new CocoonLayer<>(renderer));
        }
    }

    /** The Config button in Minecraft's mod list. */
    static void registerConfigButton() {
        net.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(
                net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new net.minecraftforge.client.ConfigScreenHandler.ConfigScreenFactory(
                        (mc, parent) -> new SettingsScreen(parent)));
    }
}
