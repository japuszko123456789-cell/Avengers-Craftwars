package com.avengers.craftwars.roster;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Every character there is. A new one is a JSON file; datapacks can add them and /reload picks them up. */
public final class Roster extends SimpleJsonResourceReloadListener {
    private static volatile Map<ResourceLocation, CharacterDef> server = Map.of(), client = Map.of();

    Roster() {
        super(new Gson(), "craftwars_characters");
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, CharacterDef> found = new LinkedHashMap<>();
        new TreeMap<>(files).forEach((id, json) -> {
            try {
                found.put(id, new CharacterDef(id, GsonHelper.convertToJsonObject(json, "character")));
            } catch (Exception e) {
                LogUtils.getLogger().error("Bad character file {}: {}", id, e.getMessage());
            }
        });
        server = found;
        LogUtils.getLogger().info("Loaded {} characters", found.size());
    }

    public static CharacterDef get(ResourceLocation id) { return id == null ? null : server.get(id); }
    public static Collection<CharacterDef> all() { return server.values(); }

    /** The client's copy, sent by the server. */
    public static CharacterDef client(ResourceLocation id) { return id == null ? null : client.get(id); }
    public static Collection<CharacterDef> clientAll() { return client.values(); }

    static void receive(Map<ResourceLocation, String> defs) {
        Map<ResourceLocation, CharacterDef> found = new LinkedHashMap<>();
        defs.forEach((id, json) -> found.put(id, new CharacterDef(id, JsonParser.parseString(json).getAsJsonObject())));
        client = found;
    }
}
