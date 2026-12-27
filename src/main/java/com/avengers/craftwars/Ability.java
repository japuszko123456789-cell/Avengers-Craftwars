package com.avengers.craftwars;

public enum Ability {
    SWING("Web Swing", "swing", "Hold to swing from ceilings and high walls.", 20),
    BARRIER("Web Barrier", "barrier", "Press on block 1, then block 2. Sneak + key: Web Zip.", 30),
    SHOT("Web Burst", "shot", "Four quick webs that hurt and slow.", 50),
    COCOON("Web Cocoon", "cocoon", "Wraps a target for 60s. Golem size max.", 1200);

    public final String title, icon, description;
    public final int cooldown; // ticks, 20 = 1 second

    Ability(String title, String icon, String description, int cooldown) {
        this.title = title;
        this.icon = icon;
        this.description = description;
        this.cooldown = cooldown;
    }
}
