package com.avengers.craftwars.roster;

/** Boss difficulties: a duel, a small group, and a raid for about five players. */
public enum Difficulty {
    DUEL("Duel", 1.0f, 0.7f, 1.45f, 1.35f, 1, 2, 2),
    SQUAD("Squad", 2.4f, 1.0f, 1.0f, 1.0f, 2, 4, 3),
    RAID("Raid", 4.5f, 1.25f, 0.72f, 0.85f, 4, 8, 3);

    public final String title;
    public final float health, damage, cooldown, windup;
    public final int targets, minions, phases;

    Difficulty(String title, float health, float damage, float cooldown, float windup,
               int targets, int minions, int phases) {
        this.title = title;
        this.health = health;
        this.damage = damage;
        this.cooldown = cooldown;
        this.windup = windup;
        this.targets = targets;
        this.minions = minions;
        this.phases = phases;
    }
}
