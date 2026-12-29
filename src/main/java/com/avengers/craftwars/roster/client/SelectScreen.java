package com.avengers.craftwars.roster.client;

import com.avengers.craftwars.roster.CharacterDef;
import com.avengers.craftwars.roster.Roster;
import com.avengers.craftwars.roster.RosterNet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Pick who to play as. */
final class SelectScreen extends Screen {
    private static final int PER_PAGE = 12;
    private int page;

    SelectScreen() {
        super(Component.literal("Characters"));
    }

    @Override
    protected void init() {
        List<CharacterDef> list = Roster.clientAll().stream().filter(d -> d.selectable).toList();
        int pages = Math.max(1, (list.size() + PER_PAGE - 1) / PER_PAGE);
        page = Math.floorMod(page, pages);
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < list.size(); i++) {
            CharacterDef d = list.get(page * PER_PAGE + i);
            addRenderableWidget(Button.builder(Component.literal(d.name + (d.faction.equals("villain") ? " (villain)" : "")),
                    b -> choose(d.id.toString())).bounds(width / 2 - 155 + (i % 2) * 160, 40 + (i / 2) * 24, 150, 20).build());
        }
        addRenderableWidget(Button.builder(Component.literal("Be yourself"), b -> choose(""))
                .bounds(width / 2 - 75, height - 30, 150, 20).build());
        if (pages > 1) {
            addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1)).bounds(width / 2 - 100, height - 30, 20, 20).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1)).bounds(width / 2 + 80, height - 30, 20, 20).build());
        }
    }

    private void turn(int by) {
        page += by;
        rebuildWidgets();
    }

    private void choose(String id) {
        RosterNet.send(new RosterNet.Select(id));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        renderBackground(g);
        g.drawCenteredString(font, title, width / 2, 16, 0xFFFFFF);
        super.render(g, mouseX, mouseY, partial);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
