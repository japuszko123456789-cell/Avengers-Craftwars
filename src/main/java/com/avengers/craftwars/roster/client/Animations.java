package com.avengers.craftwars.roster.client;

import com.google.gson.*;
import net.minecraft.util.GsonHelper;

import java.util.*;

/**
 * Blockbench (Bedrock) keyframe animations: rotation, position and scale per bone, with linear or smooth
 * (catmullrom) keys. Molang expressions are not supported; only plain numbers.
 */
final class Animations {
    private record Key(float time, float[] in, float[] out, boolean smooth) {}

    static final class Clip {
        float length;
        boolean loop, hold;
        final Map<String, List<List<Key>>> bones = new HashMap<>(); // rotation, position, scale
    }

    /** The bone offsets for one frame. */
    static final class Pose {
        private final Map<String, float[]> bones = new HashMap<>();

        float[] get(String bone) {
            float[] a = bones.get(bone);
            return a != null ? a : new float[]{0, 0, 0, 0, 0, 0, 1, 1, 1};
        }

        private float[] edit(String bone) {
            return bones.computeIfAbsent(bone, k -> new float[]{0, 0, 0, 0, 0, 0, 1, 1, 1});
        }

        void turnHead(float yaw, float pitch) {
            float[] a = edit("head");
            a[0] -= pitch;
            a[1] -= yaw;
        }

        /** Adds a clip on top of the pose at the given time in seconds. */
        void add(Clip clip, float seconds, float weight) {
            if (clip == null || weight <= 0) return;
            float t = seconds;
            if (clip.loop && clip.length > 0) t %= clip.length;
            else if (t > clip.length) {
                if (!clip.hold) return;
                t = clip.length;
            }
            float time = t;
            clip.bones.forEach((name, channels) -> {
                float[] a = edit(name);
                for (int c = 0; c < 3; c++) {
                    float[] v = sample(channels.get(c), time);
                    if (v == null) continue;
                    if (c == 0) {
                        a[0] -= v[0] * weight;
                        a[1] -= v[1] * weight;
                        a[2] += v[2] * weight;
                    } else if (c == 1) {
                        a[3] -= v[0] * weight;
                        a[4] += v[1] * weight;
                        a[5] += v[2] * weight;
                    } else {
                        for (int i = 0; i < 3; i++) a[6 + i] *= 1 + (v[i] - 1) * weight;
                    }
                }
            });
        }
    }

    private static float[] sample(List<Key> keys, float t) {
        if (keys.isEmpty()) return null;
        if (t <= keys.get(0).time) return keys.get(0).in;
        for (int i = 0; i + 1 < keys.size(); i++) {
            Key a = keys.get(i), b = keys.get(i + 1);
            if (t > b.time) continue;
            float k = (t - a.time) / Math.max(1.0E-4f, b.time - a.time);
            float[] v = new float[3];
            boolean smooth = a.smooth || b.smooth;
            float[] before = keys.get(Math.max(0, i - 1)).out, after = keys.get(Math.min(keys.size() - 1, i + 2)).in;
            for (int c = 0; c < 3; c++) {
                float p1 = a.out[c], p2 = b.in[c];
                if (!smooth) {
                    v[c] = p1 + (p2 - p1) * k;
                } else {
                    float p0 = before[c], p3 = after[c];
                    v[c] = 0.5f * (2 * p1 + (p2 - p0) * k + (2 * p0 - 5 * p1 + 4 * p2 - p3) * k * k
                            + (3 * p1 - p0 - 3 * p2 + p3) * k * k * k);
                }
            }
            return v;
        }
        return keys.get(keys.size() - 1).out;
    }

    static Map<String, Clip> parse(JsonObject file) {
        Map<String, Clip> clips = new HashMap<>();
        for (var entry : GsonHelper.getAsJsonObject(file, "animations").entrySet()) {
            JsonObject o = entry.getValue().getAsJsonObject();
            Clip clip = new Clip();
            JsonElement loop = o.get("loop");
            if (loop != null) {
                clip.hold = loop.getAsString().equals("hold_on_last_frame");
                clip.loop = !clip.hold && loop.getAsBoolean();
            }
            float last = 0;
            for (var bone : GsonHelper.getAsJsonObject(o, "bones", new JsonObject()).entrySet()) {
                JsonObject b = bone.getValue().getAsJsonObject();
                List<List<Key>> channels = new ArrayList<>();
                for (String name : new String[]{"rotation", "position", "scale"}) {
                    List<Key> keys = keys(b.get(name));
                    channels.add(keys);
                    if (!keys.isEmpty()) last = Math.max(last, keys.get(keys.size() - 1).time);
                }
                clip.bones.put(bone.getKey(), channels);
            }
            clip.length = GsonHelper.getAsFloat(o, "animation_length", last);
            clips.put(entry.getKey(), clip);
        }
        return clips;
    }

    private static List<Key> keys(JsonElement channel) {
        List<Key> keys = new ArrayList<>();
        if (channel == null) return keys;
        if (!channel.isJsonObject() || channel.getAsJsonObject().has("post")) {
            float[] v = value(channel);
            keys.add(new Key(0, v, v, false));
            return keys;
        }
        for (var e : channel.getAsJsonObject().entrySet()) {
            JsonElement v = e.getValue();
            float[] post, pre;
            boolean smooth = false;
            if (v.isJsonObject()) {
                JsonObject o = v.getAsJsonObject();
                post = value(o.has("post") ? o.get("post") : o.get("pre"));
                pre = o.has("pre") ? value(o.get("pre")) : post;
                smooth = "catmullrom".equals(GsonHelper.getAsString(o, "lerp_mode", ""));
            } else {
                post = pre = value(v);
            }
            keys.add(new Key(Float.parseFloat(e.getKey()), pre, post, smooth));
        }
        keys.sort(Comparator.comparingDouble(Key::time));
        return keys;
    }

    private static float[] value(JsonElement e) {
        if (e.isJsonObject()) e = e.getAsJsonObject().get("post");
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            return new float[]{number(a.get(0)), number(a.get(1)), number(a.get(2))};
        }
        float v = number(e);
        return new float[]{v, v, v};
    }

    private static float number(JsonElement e) {
        try {
            return e.getAsFloat();
        } catch (NumberFormatException molang) {
            return 0;
        }
    }
}
