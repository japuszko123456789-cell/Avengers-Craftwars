package com.avengers.craftwars.roster.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.Reader;
import java.util.*;

/** Loads and keeps models and animations. F3+T (reload resources) reads them again. */
final class Assets {
    private static final Map<ResourceLocation, Optional<GeoModel>> MODELS = new HashMap<>();
    private static final Map<ResourceLocation, Map<String, Animations.Clip>> CLIPS = new HashMap<>();

    static void clear() {
        MODELS.clear();
        CLIPS.clear();
    }

    private static JsonObject read(ResourceLocation id, String folder, String ending) throws Exception {
        ResourceLocation file = new ResourceLocation(id.getNamespace(), "roster/" + folder + "/" + id.getPath() + ending);
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    static GeoModel model(ResourceLocation id) {
        return MODELS.computeIfAbsent(id, k -> {
            try {
                return Optional.of(GeoModel.parse(read(k, "models", ".geo.json")));
            } catch (Exception e) {
                LogUtils.getLogger().error("Cannot load model {}: {}", k, e.toString());
                return Optional.empty();
            }
        }).orElse(null);
    }

    static Map<String, Animations.Clip> clips(ResourceLocation id) {
        return CLIPS.computeIfAbsent(id, k -> {
            try {
                return Animations.parse(read(k, "animations", ".animation.json"));
            } catch (Exception e) {
                LogUtils.getLogger().error("Cannot load animations {}: {}", k, e.toString());
                return Map.of();
            }
        });
    }
}
