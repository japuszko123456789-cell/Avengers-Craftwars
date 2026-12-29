package com.avengers.craftwars;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/** The view from inside the helmet: vitals, position, systems, a compass and target locks. */
public class JarvisHud implements IGuiOverlay {
    private static final int LINE = 0x5FD8FF, TEXT = 0xD8F6FF, WARN = 0xFF4A3A, GOOD = 0x7CFFB2;
    private int bootedAt = -1;
    private float alpha;

    private int tint(int rgb, float a) {
        return Mth.clamp((int) (a * alpha * 255), 4, 255) << 24 | rgb;
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        var me = mc.player;
        if (me == null || mc.options.hideGui || me.isSpectator() || !Power.isIron(me) || !Power.masked(me)
                || !mc.options.getCameraType().isFirstPerson()) {
            bootedAt = -1;
            return;
        }
        if (bootedAt < 0) bootedAt = ClientData.ticks;
        float since = ClientData.ticks - bootedAt + partial;
        alpha = Mth.clamp(since / 12f, 0.05f, 1);
        Font font = mc.font;
        int cx = width / 2, cy = height / 2;

        if (since < 45) { // start-up
            int sweep = (int) (height * Math.min(1, since / 14f));
            if (since < 14) g.fill(0, sweep, width, sweep + 1, tint(LINE, 0.8f));
            String hello = "J.A.R.V.I.S. ONLINE".substring(0, (int) Math.min(19, since));
            g.drawCenteredString(font, hello, cx, cy - 44, tint(TEXT, 1));
        }
        frame(g, width, height);
        compass(g, font, cx, me.getViewYRot(partial));
        arcs(g, cx, cy, me.getHealth() / me.getMaxHealth(), (float) Math.min(1, speed(me) / 36));
        vitals(g, font, 6, 6);
        position(g, font, width - 6, 6, partial);
        systems(g, font, 6, height / 2 - 26);
        targets(g, font, width, height, partial);
        if (me.getHealth() <= 6 && ClientData.ticks / 6 % 2 == 0) {
            g.drawCenteredString(font, "WARNING: VITALS CRITICAL", cx, cy - 58, tint(WARN, 1));
        }
    }

    /** Thin corner brackets, like the edge of a visor. */
    private void frame(GuiGraphics g, int w, int h) {
        for (int sx : new int[]{0, 1}) {
            for (int sy : new int[]{0, 1}) {
                int x = sx == 0 ? 2 : w - 3, y = sy == 0 ? 2 : h - 3, dx = sx == 0 ? 1 : -1, dy = sy == 0 ? 1 : -1;
                for (int i = 0; i < 30; i++) {
                    g.fill(x + dx * i, y, x + dx * i + 1, y + 1, tint(LINE, 0.8f - i / 45f));
                    g.fill(x, y + dy * i, x + 1, y + dy * i + 1, tint(LINE, 0.8f - i / 45f));
                }
            }
        }
    }

    private void compass(GuiGraphics g, Font font, int cx, float yaw) {
        float heading = Mth.positiveModulo(yaw + 180, 360); // 0 is north
        for (int d = 0; d < 360; d += 15) {
            float off = Mth.wrapDegrees(d - heading);
            if (Math.abs(off) > 60) continue;
            int x = cx + Math.round(off * 1.2f);
            float fade = 1 - Math.abs(off) / 70;
            g.fill(x, 14, x + 1, d % 45 == 0 ? 18 : 16, tint(LINE, fade));
            if (d % 90 == 0) g.drawCenteredString(font, new String[]{"N", "E", "S", "W"}[d / 90], x, 4, tint(TEXT, fade));
        }
        g.fill(cx, 19, cx + 1, 23, tint(TEXT, 1));
    }

    /** Health on the left of the crosshair, speed on the right. */
    private void arcs(GuiGraphics g, int cx, int cy, float health, float speed) {
        for (int i = 0; i <= 40; i++) {
            double a = Math.toRadians(-50 + i * 2.5);
            int dx = (int) Math.round(Math.cos(a) * 46), y = cy - (int) Math.round(Math.sin(a) * 46);
            boolean h = i <= health * 40, s = i <= speed * 40;
            g.fill(cx - dx - 1, y, cx - dx + 1, y + 1, tint(h ? health < 0.35f ? WARN : LINE : 0x1C3A48, h ? 0.9f : 0.7f));
            g.fill(cx + dx - 1, y, cx + dx + 1, y + 1, tint(s && speed > 0 ? GOOD : 0x1C3A48, s ? 0.9f : 0.7f));
        }
    }

    private void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, tint(0x04141E, 0.45f));
        g.fill(x, y, x + w, y + 1, tint(LINE, 0.9f));
        g.fill(x, y, x + 1, y + 8, tint(LINE, 0.9f));
        g.fill(x + w - 1, y + h - 8, x + w, y + h, tint(LINE, 0.9f));
        g.fill(x, y + h - 1, x + w, y + h, tint(LINE, 0.35f));
    }

    private static void text(GuiGraphics g, Font font, String s, int x, int y, int colour) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, s, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void vitals(GuiGraphics g, Font font, int x, int y) {
        var me = Minecraft.getInstance().player;
        panel(g, x, y, 92, 44);
        text(g, font, "VITALS", x + 4, y + 3, tint(LINE, 1));
        float health = me.getHealth() / me.getMaxHealth();
        text(g, font, String.format("HEALTH  %.0f / %.0f", me.getHealth(), me.getMaxHealth()), x + 4, y + 12,
                tint(health < 0.35f ? WARN : TEXT, 1));
        for (int i = 0; i < 20; i++) {
            g.fill(x + 4 + i * 4, y + 20, x + 7 + i * 4, y + 24,
                    tint(i < Math.round(health * 20) ? health < 0.35f ? WARN : GOOD : 0x1C3A48, 0.95f));
        }
        text(g, font, "ARMOUR  " + me.getArmorValue() + " / 20", x + 4, y + 27, tint(TEXT, 1));
        text(g, font, "ENERGY  " + me.getFoodData().getFoodLevel() * 5 + "%", x + 4, y + 35, tint(TEXT, 1));
    }

    private static double speed(net.minecraft.world.entity.Entity e) {
        return e.position().distanceTo(new Vec3(e.xo, e.yo, e.zo)) * 20;
    }

    private void position(GuiGraphics g, Font font, int right, int y, float partial) {
        var me = Minecraft.getInstance().player;
        int x = right - 82;
        panel(g, x, y, 82, 52);
        text(g, font, "NAVIGATION", x + 4, y + 3, tint(LINE, 1));
        BlockPos at = me.blockPosition();
        text(g, font, "X  " + at.getX(), x + 4, y + 12, tint(TEXT, 1));
        text(g, font, "Y  " + at.getY(), x + 4, y + 20, tint(TEXT, 1));
        text(g, font, "Z  " + at.getZ(), x + 4, y + 28, tint(TEXT, 1));
        int above = 0;
        while (above < 200 && me.level().isEmptyBlock(at.below(above + 1))) above++;
        text(g, font, "ALT  " + (above >= 200 ? "200+" : above) + " m", x + 4, y + 36, tint(TEXT, 1));
        text(g, font, String.format("SPD  %.0f m/s", speed(me)), x + 4, y + 44, tint(TEXT, 1));
    }

    private void systems(GuiGraphics g, Font font, int x, int y) {
        var me = Minecraft.getInstance().player;
        panel(g, x, y, 92, 46);
        text(g, font, "SYSTEMS", x + 4, y + 3, tint(LINE, 1));
        String[] names = {"FLIGHT", "REPULSORS", "UNIBEAM", "LASERS"};
        Ability[] abilities = Hero.IRONMAN.abilities;
        for (int i = 0; i < 4; i++) {
            int left = ClientData.COOLDOWN[abilities[i].ordinal()];
            boolean flight = i == 0;
            String state = flight ? Power.flying(me) ? "ACTIVE" : "OFF"
                    : left > 10 ? (left + 19) / 20 + "s" : "READY";
            text(g, font, names[i], x + 4, y + 12 + i * 8, tint(TEXT, 1));
            text(g, font, state, x + 62, y + 12 + i * 8,
                    tint(flight ? Power.flying(me) ? GOOD : LINE : left > 10 ? 0xFFC04A : GOOD, 1));
        }
    }

    /** Red marks on hostiles, and a lock with name, health and range on whatever you look at. */
    private void targets(GuiGraphics g, Font font, int width, int height, float partial) {
        Minecraft mc = Minecraft.getInstance();
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 eye = camera.getPosition();
        Vec3 look = new Vec3(camera.getLookVector().x(), camera.getLookVector().y(), camera.getLookVector().z());
        Vec3 up = new Vec3(camera.getUpVector().x(), camera.getUpVector().y(), camera.getUpVector().z());
        Vec3 left = new Vec3(camera.getLeftVector().x(), camera.getLeftVector().y(), camera.getLeftVector().z());
        double scale = height / 2.0 / Math.tan(Math.toRadians(Motion.worldFov) / 2);
        LivingEntity locked = null;
        double best = 0.985;
        int hostiles = 0;
        for (var e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity living) || e == mc.player || !living.isAlive() || e.distanceTo(mc.player) > 40) continue;
            boolean hostile = e instanceof Enemy;
            if (hostile) hostiles++;
            Vec3 d = e.getPosition(partial).add(0, e.getBbHeight() / 2, 0).subtract(eye);
            double facing = d.normalize().dot(look);
            if (facing < 0.3 || !mc.player.hasLineOfSight(e)) continue;
            if (facing > best) {
                best = facing;
                locked = living;
            }
            if (hostile) {
                int x = (int) (width / 2 - d.dot(left) / d.dot(look) * scale);
                int y = (int) (height / 2 - d.dot(up) / d.dot(look) * scale - e.getBbHeight() / 2 / d.dot(look) * scale) - 5;
                for (int k = 0; k < 3; k++) g.fill(x - 2 + k, y + k, x + 3 - k, y + k + 1, tint(WARN, 0.95f));
            }
        }
        text(g, font, "THREATS  " + hostiles, width / 2 - 20, 26, tint(hostiles > 0 ? WARN : LINE, 0.9f));
        if (locked == null) return;
        Vec3 d = locked.getPosition(partial).add(0, locked.getBbHeight() / 2, 0).subtract(eye);
        double depth = d.dot(look);
        int x = (int) (width / 2 - d.dot(left) / depth * scale);
        int y = (int) (height / 2 - d.dot(up) / depth * scale);
        int hw = (int) Mth.clamp(locked.getBbWidth() * 0.65 / depth * scale, 6, 80);
        int hh = (int) Mth.clamp(locked.getBbHeight() * 0.6 / depth * scale, 8, 100);
        int colour = tint(locked instanceof Enemy ? WARN : LINE, 0.95f);
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                int px = x + sx * hw, py = y + sy * hh;
                g.fill(Math.min(px, px - sx * 5), py, Math.max(px, px - sx * 5) + 1, py + 1, colour);
                g.fill(px, Math.min(py, py - sy * 5), px + 1, Math.max(py, py - sy * 5) + 1, colour);
            }
        }
        int tx = x + hw + 5;
        text(g, font, locked.getName().getString().toUpperCase(java.util.Locale.ROOT), tx, y - 9, colour);
        text(g, font, String.format("HP %.0f / %.0f", locked.getHealth(), locked.getMaxHealth()), tx, y - 1, tint(TEXT, 1));
        text(g, font, String.format("%.0f m", locked.distanceTo(mc.player)), tx, y + 7, tint(TEXT, 1));
    }
}
