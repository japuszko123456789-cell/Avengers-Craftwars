package com.avengers.craftwars.roster;

/** The building blocks every character's abilities are made from. */
public enum AbilityType {
    MELEE, PROJECTILE, AREA, ZONES, BEAM, SUMMON, GRAB, TELEPORT, DASH, FLIGHT, BUFF;

    static AbilityType byName(String name) {
        return valueOf(name.toUpperCase(java.util.Locale.ROOT));
    }
}
