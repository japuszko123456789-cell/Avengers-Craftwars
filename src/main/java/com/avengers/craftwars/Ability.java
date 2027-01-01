package com.avengers.craftwars;

public enum Ability {
    SWING("Web Swing", "swing", "Swing from ceilings and high walls.", 6),
    BARRIER("Web Barrier", "barrier", "Two blocks: wall. Sneak: zip.", 30),
    SHOT("Web Burst", "shot", "Four quick webs that hurt and slow.", 50),
    COCOON("Web Cocoon", "cocoon", "10 webs: land 7 to cocoon. Golem size max.", 1200),
    CALL("Call Suit", "call", "The suit flies in and locks on, piece by piece.", 100),
    FLIGHT("Flight", "flight", "Fly where you look. Sprint to boost.", 10),
    BLASTER("Repulsors", "blaster", "Fires a small laser bolt from your palm.", 24),
    UNIBEAM("Unibeam", "unibeam", "Charge up, then a laser from the chest.", 300),
    LASERS("Wrist Lasers", "lasers", "Spin and slice everything around you.", 240),
    TIME("Time Stone", "time", "Stops everything around you for 8 seconds.", 500),
    SHIELD("Mystic Shield", "shield", "Blocks all attacks from the front.", 300),
    BANDS("Crimson Bands", "bands", "Wraps your target and holds it still.", 300),
    PORTAL("Sling Ring", "portal", "Hit 4 keys to open a far-off portal.", 1800),
    SMASH("Smash", "smash", "Both fists into the ground.", 100),
    CLAP("Thunder Clap", "clap", "A clap that blows everything away.", 160),
    LEAP("Leap", "leap", "Jump far where you look, land hard.", 60),
    THROW("Grab and Throw", "throw", "Lift a creature. Press again to hurl it.", 100),
    VINE("Vine Lash", "vine", "Your arm runs through a whole line.", 80),
    BARKDOME("We Are Groot", "barkdome", "A ball of branches keeps all inside safe.", 500),
    FIREFLIES("Fireflies", "fireflies", "Light, healing, and shows hidden mobs.", 600),
    ROOTS("Root Grip", "roots", "Roots hold everything around you.", 300);

    public final String title, icon, description;
    public final int cooldown; // ticks, 20 = 1 second

    Ability(String title, String icon, String description, int cooldown) {
        this.title = title;
        this.icon = icon;
        this.description = description;
        this.cooldown = cooldown;
    }
}
