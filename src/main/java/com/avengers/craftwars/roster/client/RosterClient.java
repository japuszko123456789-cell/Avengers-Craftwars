package com.avengers.craftwars.roster.client;

import com.avengers.craftwars.ClientSetup;
import com.avengers.craftwars.roster.*;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/** Client side of the roster: keys, drawing players as their character, the boss bar and the HUD. */
public final class RosterClient {
    public static final KeyMapping SELECT = new KeyMapping("key.avengerscraftwars.characters",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.avengerscraftwars");

    private static final class Acting {
        String anim = "";
        int start;
    }

    private static final class Boss {
        int phase = 1, phases = 3, castAt = -100;
        String difficulty = "", casting = "";
        float shown = 1, ghost = 1;
    }

    private static final Map<UUID, ResourceLocation> CHOSEN = new HashMap<>();
    private static final Map<Integer, Acting> ACTING = new HashMap<>();
    private static final Map<UUID, Boss> BOSSES = new HashMap<>();
    private static final Map<Integer, int[]> COOLDOWN = new HashMap<>(); // slot -> {ready at, length}
    private static int ticks;

    public static void selected(RosterNet.Selected m) {
        if (m.character().isEmpty()) CHOSEN.remove(m.player());
        else CHOSEN.put(m.player(), ResourceLocation.tryParse(m.character()));
        if (Minecraft.getInstance().player != null && Minecraft.getInstance().player.getUUID().equals(m.player())) {
            COOLDOWN.clear();
        }
    }

    public static void anim(RosterNet.Anim m) {
        Acting a = ACTING.computeIfAbsent(m.entity(), k -> new Acting());
        a.anim = m.anim();
        a.start = ticks;
    }

    public static void cooldown(RosterNet.Cooldown m) {
        COOLDOWN.put(m.slot(), new int[]{ticks + m.ticks(), Math.max(1, m.ticks())});
    }

    public static void bar(RosterNet.Bar m) {
        Boss b = BOSSES.computeIfAbsent(m.bar(), k -> new Boss());
        if (m.phase() > 0) {
            b.phase = m.phase();
            b.phases = m.phases();
            b.difficulty = m.difficulty();
        }
        if (!m.casting().isEmpty()) {
            b.casting = m.casting();
            b.castAt = ticks;
        }
    }

    static CharacterDef mine() {
        Player p = Minecraft.getInstance().player;
        return p == null ? null : Roster.client(CHOSEN.get(p.getUUID()));
    }

    @Mod.EventBusSubscriber(modid = com.avengers.craftwars.CraftwarsMod.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static final class Setup {
        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(RosterMod.ENTITY.get(), CharacterRenderer::new);
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent event) {
            event.register(SELECT);
        }

        @SubscribeEvent
        public static void overlay(RegisterGuiOverlaysEvent event) {
            event.registerAboveAll("roster", RosterClient::hud);
        }

        @SubscribeEvent
        public static void reload(RegisterClientReloadListenersEvent event) {
            event.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) manager -> Assets.clear());
        }
    }

    @Mod.EventBusSubscriber(modid = com.avengers.craftwars.CraftwarsMod.ID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.isPaused()) return;
            ticks++;
            while (SELECT.consumeClick()) if (mc.screen == null) mc.setScreen(new SelectScreen());
            CharacterDef def = mine();
            if (def == null || mc.screen != null) return;
            int slots = Math.min(def.skills.size(), ClientSetup.KEYS.length);
            for (int i = 0; i < slots; i++) {
                boolean pressed = false;
                while (ClientSetup.KEYS[i].consumeClick()) pressed = true;
                if (pressed) RosterNet.send(new RosterNet.Use(i));
            }
        }

        @SubscribeEvent
        public static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
            CHOSEN.clear();
            ACTING.clear();
            BOSSES.clear();
            COOLDOWN.clear();
        }

        @SubscribeEvent
        public static void player(RenderPlayerEvent.Pre event) {
            Player p = event.getEntity();
            CharacterDef def = Roster.client(CHOSEN.get(p.getUUID()));
            if (def == null) return;
            event.setCanceled(true);
            if (p.isInvisible() || p.isSpectator()) return;
            float partial = event.getPartialTick();
            PoseStack pose = event.getPoseStack();
            Acting a = ACTING.get(p.getId());
            CharacterRenderer.draw(def, p, partial, pose, event.getMultiBufferSource(), event.getPackedLight(),
                    a == null ? "" : a.anim, a == null ? 0 : (ticks - a.start + partial) / 20f);
            Minecraft mc = Minecraft.getInstance();
            if (p != mc.player && !p.isCrouching() && p.distanceToSqr(mc.player) < 64 * 64) { // name tag
                pose.pushPose();
                pose.translate(0, def.height * def.scale + 0.35, 0);
                pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                pose.scale(-0.025f, -0.025f, 0.025f);
                var name = p.getDisplayName();
                mc.font.drawInBatch(name, -mc.font.width(name) / 2f, 0, 0xFFFFFFFF, false, pose.last().pose(),
                        event.getMultiBufferSource(), net.minecraft.client.gui.Font.DisplayMode.NORMAL, 0x60000000,
                        event.getPackedLight());
                pose.popPose();
            }
        }

        /** Our own boss bar: phase marks, a trail showing fresh damage and a warning when a move starts. */
        @SubscribeEvent
        public static void bossBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
            BossEvent bar = event.getBossEvent();
            Boss b = BOSSES.get(bar.getId());
            if (b == null) return;
            event.setCanceled(true);
            GuiGraphics g = event.getGuiGraphics();
            var font = Minecraft.getInstance().font;
            int screen = event.getWindow().getGuiScaledWidth();
            int width = Math.min(240, screen - 40), x = (screen - width) / 2, y = event.getY() + 2;
            float now = bar.getProgress();
            b.shown += (now - b.shown) * 0.25f;
            b.ghost = b.ghost < b.shown ? b.shown : b.ghost - Math.min(b.ghost - b.shown, 0.003f);
            int colour = b.phase >= 3 ? 0xFFE8402A : b.phase == 2 ? 0xFFE08A1E : 0xFF8F4FE0;
            float pulse = (Mth.sin(ticks * 0.2f) + 1) / 2;
            g.drawCenteredString(font, bar.getName().copy().append("  [" + b.difficulty + "]"), screen / 2, y - 1, 0xFFFFFF);
            int top = y + 10;
            g.fill(x - 3, top - 3, x + width + 3, top + 11, (int) (40 + pulse * 70) << 24 | colour & 0xFFFFFF);
            g.fill(x - 1, top - 1, x + width + 1, top + 9, 0xFF0B0810);
            g.fill(x, top, x + (int) (width * b.ghost), top + 8, 0xFFF4E6C0);
            g.fillGradient(x, top, x + (int) (width * b.shown), top + 8, colour, colour & 0xFF9F9F9F);
            g.fill(x, top, x + (int) (width * b.shown), top + 2, 0x60FFFFFF);
            for (int i = 1; i < b.phases; i++) {
                int mark = x + (int) (width * (b.phases == 2 ? 0.66f : i / 3f));
                g.fill(mark - 1, top - 2, mark + 1, top + 10, 0xFFFFFFFF);
            }
            boolean casting = ticks - b.castAt < 30;
            if (casting) g.drawCenteredString(font, "! " + b.casting + " !", screen / 2, top + 12, pulse > 0.5 ? 0xFFFF5040 : 0xFFFFD060);
            event.setIncrement(casting ? 36 : 28);
        }
    }

    private static void hud(ForgeGui gui, GuiGraphics g, float partial, int width, int height) {
        Minecraft mc = Minecraft.getInstance();
        CharacterDef def = mine();
        if (def == null || mc.options.hideGui) return;
        var font = mc.font;
        int slots = Math.min(def.skills.size(), ClientSetup.KEYS.length);
        int y = height - 14 - slots * 14;
        g.drawString(font, def.name, 6, y - 12, 0xFFD060);
        for (int i = 0; i < slots; i++) {
            CharacterDef.Skill s = def.skills.get(i);
            int[] c = COOLDOWN.get(i);
            float left = c == null ? 0 : Mth.clamp((c[0] - ticks - partial) / c[1], 0, 1);
            String key = ClientSetup.KEYS[i].getTranslatedKeyMessage().getString();
            String text = "[" + key + "] " + s.name;
            int w = Math.max(100, font.width(text) + 8), row = y + i * 14;
            g.fill(4, row, 4 + w, row + 12, 0x90000000);
            g.fill(4, row + 11, 4 + (int) (w * (1 - left)), row + 12, s.ultimate ? 0xFFFFC030 : 0xFF50C0FF);
            g.drawString(font, text, 8, row + 2, left > 0 ? 0x808080 : 0xFFFFFF);
        }
    }
}
