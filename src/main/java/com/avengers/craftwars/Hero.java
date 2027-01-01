package com.avengers.craftwars;

import net.minecraft.resources.ResourceLocation;

/**
 * The superheroes in the mod. To add one: add an entry here with its suit skin and abilities,
 * register a syringe for it in CraftwarsMod, and write its ability code.
 * Only ever add new heroes at the end, because players save the number.
 */
public enum Hero {
    SPIDERMAN("Spider-Man", "spiderman", new Ability[]{Ability.SWING, Ability.BARRIER, Ability.SHOT, Ability.COCOON}),
    IRONMAN("Iron Man", "ironman", new Ability[]{Ability.FLIGHT, Ability.BLASTER, Ability.UNIBEAM, Ability.LASERS}),
    DOCTOR_STRANGE("Doctor Strange", "doctorstrange",
            new Ability[]{Ability.TIME, Ability.SHIELD, Ability.BANDS, Ability.PORTAL}),
    HULK("Hulk", "hulk", new Ability[]{Ability.LEAP, Ability.CLAP, Ability.SMASH, Ability.THROW}),
    GROOT("Groot", "groot", new Ability[]{Ability.VINE, Ability.BARKDOME, Ability.FIREFLIES, Ability.ROOTS});

    public final String title;
    public final ResourceLocation suit;
    public final Ability[] abilities;

    Hero(String title, String skin, Ability[] abilities) {
        this.title = title;
        this.suit = new ResourceLocation(CraftwarsMod.ID, "textures/entity/" + skin + ".png");
        this.abilities = abilities;
    }

    /** The four slots as they are right now; null is an empty slot. */
    public Ability[] loadout(boolean suited) {
        if ((this == HULK || this == GROOT) && !suited) return new Ability[4]; // nothing until you turn
        return this == IRONMAN && !suited ? new Ability[]{Ability.CALL, null, null, null} : abilities;
    }
}
