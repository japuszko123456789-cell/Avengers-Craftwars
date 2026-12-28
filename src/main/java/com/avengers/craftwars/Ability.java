package com.avengers.craftwars;

public enum Ability {
    SWING("Web Swing", "swing", "Swing from ceilings and high walls.", 6),
    BARRIER("Web Barrier", "barrier", "Two blocks: wall. Cocoon: lead. Sneak: zip.", 30),
    SHOT("Web Burst", "shot", "Four quick webs that hurt and slow.", 50),
    COCOON("Web Cocoon", "cocoon", "10 webs: land 7 to cocoon. Golem size max.", 1200);

    public final String title, icon, description;
    public final int cooldown; // ticks, 20 = 1 second

    Ability(String title, String icon, String description, int cooldown) {
        this.title = title;
        this.icon = icon;
        this.description = description;
        this.cooldown = cooldown;
    }
}
