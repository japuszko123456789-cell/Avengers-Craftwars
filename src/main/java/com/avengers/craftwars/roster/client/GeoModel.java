package com.avengers.craftwars.roster.client;

import com.google.gson.*;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.GsonHelper;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.*;

/**
 * A Blockbench "Bedrock entity" model (.geo.json), read and drawn with plain Minecraft rendering.
 * Cubes may use box UV or per-face UV; bones may have parents, pivots and rotations.
 */
final class GeoModel {
    private static final class Bone {
        String name;
        float px, py, pz, rx, ry, rz;
        final List<Cube> cubes = new ArrayList<>();
        final List<Bone> children = new ArrayList<>();
    }

    private static final class Cube {
        float px, py, pz, rx, ry, rz;
        final List<float[]> quads = new ArrayList<>(); // nx ny nz, then 4 x (x y z u v)
    }

    private final List<Bone> roots = new ArrayList<>();

    static GeoModel parse(JsonObject file) {
        JsonObject geo = GsonHelper.getAsJsonArray(file, "minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = GsonHelper.getAsJsonObject(geo, "description");
        float tw = GsonHelper.getAsFloat(description, "texture_width", 64);
        float th = GsonHelper.getAsFloat(description, "texture_height", 64);
        GeoModel model = new GeoModel();
        Map<String, Bone> byName = new LinkedHashMap<>();
        Map<Bone, String> parents = new HashMap<>();
        for (JsonElement element : GsonHelper.getAsJsonArray(geo, "bones")) {
            JsonObject o = element.getAsJsonObject();
            Bone bone = new Bone();
            bone.name = GsonHelper.getAsString(o, "name");
            float[] p = vec(o, "pivot"), r = vec(o, "rotation");
            bone.px = -p[0];
            bone.py = p[1];
            bone.pz = p[2];
            bone.rx = -r[0];
            bone.ry = -r[1];
            bone.rz = r[2];
            boolean mirror = GsonHelper.getAsBoolean(o, "mirror", false);
            for (JsonElement c : GsonHelper.getAsJsonArray(o, "cubes", new JsonArray())) {
                bone.cubes.add(cube(c.getAsJsonObject(), tw, th, mirror));
            }
            byName.put(bone.name, bone);
            if (o.has("parent")) parents.put(bone, o.get("parent").getAsString());
        }
        for (Bone bone : byName.values()) {
            Bone parent = byName.get(parents.get(bone));
            if (parent == null) model.roots.add(bone);
            else parent.children.add(bone);
        }
        return model;
    }

    private static float[] vec(JsonObject o, String key) {
        if (!o.has(key)) return new float[3];
        JsonArray a = o.getAsJsonArray(key);
        return new float[]{a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat()};
    }

    private static Cube cube(JsonObject o, float tw, float th, boolean boneMirror) {
        Cube cube = new Cube();
        float[] origin = vec(o, "origin"), size = vec(o, "size"), p = vec(o, "pivot"), r = vec(o, "rotation");
        cube.px = -p[0];
        cube.py = p[1];
        cube.pz = p[2];
        cube.rx = -r[0];
        cube.ry = -r[1];
        cube.rz = r[2];
        float g = GsonHelper.getAsFloat(o, "inflate", 0);
        float x0 = -(origin[0] + size[0]) - g, x1 = -origin[0] + g;
        float y0 = origin[1] - g, y1 = origin[1] + size[1] + g;
        float z0 = origin[2] - g, z1 = origin[2] + size[2] + g;
        boolean mirror = GsonHelper.getAsBoolean(o, "mirror", boneMirror);

        // corners of each face as seen from outside: top left, top right, bottom right, bottom left
        float[][] north = {{x1, y1, z0}, {x0, y1, z0}, {x0, y0, z0}, {x1, y0, z0}};
        float[][] south = {{x0, y1, z1}, {x1, y1, z1}, {x1, y0, z1}, {x0, y0, z1}};
        float[][] east = {{x1, y1, z1}, {x1, y1, z0}, {x1, y0, z0}, {x1, y0, z1}};
        float[][] west = {{x0, y1, z0}, {x0, y1, z1}, {x0, y0, z1}, {x0, y0, z0}};
        float[][] up = {{x1, y1, z1}, {x0, y1, z1}, {x0, y1, z0}, {x1, y1, z0}};
        float[][] down = {{x1, y0, z0}, {x0, y0, z0}, {x0, y0, z1}, {x1, y0, z1}};

        if (o.has("uv") && o.get("uv").isJsonObject()) {
            JsonObject faces = o.getAsJsonObject("uv");
            face(cube, faces, "north", north, 0, 0, -1, tw, th);
            face(cube, faces, "south", south, 0, 0, 1, tw, th);
            face(cube, faces, "east", east, 1, 0, 0, tw, th);
            face(cube, faces, "west", west, -1, 0, 0, tw, th);
            face(cube, faces, "up", up, 0, 1, 0, tw, th);
            face(cube, faces, "down", down, 0, -1, 0, tw, th);
        } else {
            float u = 0, v = 0;
            if (o.has("uv")) {
                u = o.getAsJsonArray("uv").get(0).getAsFloat();
                v = o.getAsJsonArray("uv").get(1).getAsFloat();
            }
            float w = (float) Math.floor(size[0]), h = (float) Math.floor(size[1]), d = (float) Math.floor(size[2]);
            quad(cube, mirror ? west : east, mirror ? -1 : 1, 0, 0, u, v + d, d, h, tw, th, mirror);
            quad(cube, north, 0, 0, -1, u + d, v + d, w, h, tw, th, mirror);
            quad(cube, mirror ? east : west, mirror ? 1 : -1, 0, 0, u + d + w, v + d, d, h, tw, th, mirror);
            quad(cube, south, 0, 0, 1, u + d + w + d, v + d, w, h, tw, th, mirror);
            quad(cube, up, 0, 1, 0, u + d, v, w, d, tw, th, mirror);
            quad(cube, down, 0, -1, 0, u + d + w, v, w, d, tw, th, mirror);
        }
        return cube;
    }

    private static void face(Cube cube, JsonObject faces, String name, float[][] c, int nx, int ny, int nz,
                             float tw, float th) {
        if (!faces.has(name)) return;
        JsonObject f = faces.getAsJsonObject(name);
        JsonArray uv = f.getAsJsonArray("uv"), size = f.getAsJsonArray("uv_size");
        quad(cube, c, nx, ny, nz, uv.get(0).getAsFloat(), uv.get(1).getAsFloat(),
                size.get(0).getAsFloat(), size.get(1).getAsFloat(), tw, th, false);
    }

    private static void quad(Cube cube, float[][] c, int nx, int ny, int nz, float u, float v, float w, float h,
                             float tw, float th, boolean mirror) {
        float u0 = (mirror ? u + w : u) / tw, u1 = (mirror ? u : u + w) / tw, v0 = v / th, v1 = (v + h) / th;
        float[][] uv = {{u0, v0}, {u1, v0}, {u1, v1}, {u0, v1}};
        float[] q = new float[23];
        q[0] = nx;
        q[1] = ny;
        q[2] = nz;
        for (int i = 0; i < 4; i++) {
            q[3 + i * 5] = c[i][0];
            q[4 + i * 5] = c[i][1];
            q[5 + i * 5] = c[i][2];
            q[6 + i * 5] = uv[i][0];
            q[7 + i * 5] = uv[i][1];
        }
        cube.quads.add(q);
    }

    void render(PoseStack pose, VertexConsumer out, int light, int overlay, Animations.Pose animation) {
        pose.pushPose();
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        for (Bone b : roots) bone(b, pose, out, light, overlay, animation);
        pose.popPose();
    }

    private static void turn(PoseStack pose, float x, float y, float z) {
        if (z != 0) pose.mulPose(Axis.ZP.rotationDegrees(z));
        if (y != 0) pose.mulPose(Axis.YP.rotationDegrees(y));
        if (x != 0) pose.mulPose(Axis.XP.rotationDegrees(x));
    }

    private void bone(Bone b, PoseStack pose, VertexConsumer out, int light, int overlay, Animations.Pose animation) {
        float[] a = animation.get(b.name); // rotation, position, scale
        pose.pushPose();
        pose.translate(b.px + a[3], b.py + a[4], b.pz + a[5]);
        turn(pose, b.rx + a[0], b.ry + a[1], b.rz + a[2]);
        pose.scale(a[6], a[7], a[8]);
        pose.translate(-b.px, -b.py, -b.pz);
        for (Cube c : b.cubes) {
            pose.pushPose();
            if (c.rx != 0 || c.ry != 0 || c.rz != 0) {
                pose.translate(c.px, c.py, c.pz);
                turn(pose, c.rx, c.ry, c.rz);
                pose.translate(-c.px, -c.py, -c.pz);
            }
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            for (float[] q : c.quads) {
                for (int i = 0; i < 4; i++) {
                    int at = 3 + i * 5;
                    out.vertex(m, q[at], q[at + 1], q[at + 2]).color(1f, 1f, 1f, 1f).uv(q[at + 3], q[at + 4])
                            .overlayCoords(overlay == 0 ? OverlayTexture.NO_OVERLAY : overlay).uv2(light)
                            .normal(n, q[0], q[1], q[2]).endVertex();
                }
            }
            pose.popPose();
        }
        for (Bone child : b.children) bone(child, pose, out, light, overlay, animation);
        pose.popPose();
    }
}
