package com.avengers.craftwars.roster;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;

import java.util.ArrayList;
import java.util.List;

/** One hero or villain, read from data/&lt;namespace&gt;/craftwars_characters/&lt;id&gt;.json. */
public final class CharacterDef {
    public final ResourceLocation id, model, texture, animations;
    public final String name, faction;
    public final float width, height, scale;
    public final double health, speed, armor;
    public final boolean selectable, boss;
    public final List<Skill> skills = new ArrayList<>();
    public final List<JsonObject> equipment = new ArrayList<>();
    public final String json;

    /** One ability of one character: a type plus its numbers. */
    public static final class Skill {
        public final String id, name, anim, summon, particle, sound;
        public final AbilityType type;
        public final int length, windup, cooldown, count, duration, minPhase;
        public final float damage, range, radius, speed, knockback, lift, breakDamage;
        public final boolean ultimate, lightning;

        Skill(JsonObject o) {
            id = GsonHelper.getAsString(o, "id");
            name = GsonHelper.getAsString(o, "name", id);
            type = AbilityType.byName(GsonHelper.getAsString(o, "type"));
            anim = GsonHelper.getAsString(o, "anim", id);
            length = Math.max(1, GsonHelper.getAsInt(o, "length", 20));
            windup = Math.min(length, Math.max(0, GsonHelper.getAsInt(o, "windup", 8)));
            cooldown = GsonHelper.getAsInt(o, "cooldown", 60);
            count = GsonHelper.getAsInt(o, "count", 1);
            duration = GsonHelper.getAsInt(o, "duration", 40);
            minPhase = GsonHelper.getAsInt(o, "min_phase", 1);
            damage = GsonHelper.getAsFloat(o, "damage", 4);
            range = GsonHelper.getAsFloat(o, "range", 8);
            radius = GsonHelper.getAsFloat(o, "radius", 3);
            speed = GsonHelper.getAsFloat(o, "speed", 1.2f);
            knockback = GsonHelper.getAsFloat(o, "knockback", 0.6f);
            lift = GsonHelper.getAsFloat(o, "lift", 0.3f);
            breakDamage = GsonHelper.getAsFloat(o, "break_damage", 12);
            ultimate = GsonHelper.getAsBoolean(o, "ultimate", false);
            lightning = GsonHelper.getAsBoolean(o, "lightning", false);
            summon = GsonHelper.getAsString(o, "summon", "");
            particle = GsonHelper.getAsString(o, "particle", "minecraft:crit");
            sound = GsonHelper.getAsString(o, "sound", "");
        }
    }

    public CharacterDef(ResourceLocation id, JsonObject o) {
        this.id = id;
        json = o.toString();
        name = GsonHelper.getAsString(o, "name", id.getPath());
        faction = GsonHelper.getAsString(o, "faction", "hero");
        model = new ResourceLocation(GsonHelper.getAsString(o, "model", id.toString()));
        texture = new ResourceLocation(GsonHelper.getAsString(o, "texture",
                id.getNamespace() + ":textures/roster/" + id.getPath() + ".png"));
        animations = new ResourceLocation(GsonHelper.getAsString(o, "animations", model.toString()));
        width = GsonHelper.getAsFloat(o, "width", 0.6f);
        height = GsonHelper.getAsFloat(o, "height", 1.95f);
        scale = GsonHelper.getAsFloat(o, "scale", 1);
        health = GsonHelper.getAsDouble(o, "health", 20);
        speed = GsonHelper.getAsDouble(o, "speed", 1);
        armor = GsonHelper.getAsDouble(o, "armor", 0);
        selectable = GsonHelper.getAsBoolean(o, "selectable", true);
        boss = GsonHelper.getAsBoolean(o, "boss", false);
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "abilities", new JsonArray())) {
            skills.add(new Skill(e.getAsJsonObject()));
        }
        for (JsonElement e : GsonHelper.getAsJsonArray(o, "equipment", new JsonArray())) {
            equipment.add(e.getAsJsonObject());
        }
    }
}
