package com.avengers.craftwars;

public enum Ability {
    SWING("Web Swing", "Mobility", "Hold to swing. Let go to fling yourself forward.", 20),
    ZIP("Web Zip", "Mobility", "Yank yourself to the block you are looking at.", 40),
    SHOT("Web Shot", "Fight", "Hit a target from range and web up its legs.", 30),
    YANK("Web Yank", "Fight", "Pull a target to you and slam it for big damage.", 80);

    public final String title, type, description;
    public final int cooldown; // ticks, 20 = 1 second

    Ability(String title, String type, String description, int cooldown) {
        this.title = title;
        this.type = type;
        this.description = description;
        this.cooldown = cooldown;
    }
}
