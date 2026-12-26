package com.thormod.combat;

/** Ability state. The server owns it and clients only mirror it. */
public enum Phase {
    NONE, CHARGE, LAUNCH, HOVER, DIVE, LANDING,
    /** Gungnir beam and Thunderbolt smite wind-up. */
    CAST,
    /** Standing in the rainbow bridge. */
    BIFROST;

    public static final int LAUNCH_TICKS = 30;
    /** Hammer whirl before take-off. */
    public static final int WHIRL_TICKS = 10;
    public static final int LANDING_TICKS = 28;
    public static final int CAST_TICKS = 16;
    /** The beam or smite lands on this tick of the cast. */
    public static final int CAST_HIT = 6;
    public static final int BIFROST_TICKS = 30;
    public static final int BIFROST_JUMP = 20;
    /** Ticks of hovering before the hammer starts pulling forward. */
    public static final int CRUISE_DELAY = 12;

    public boolean airborne() {
        return this == LAUNCH || this == HOVER || this == DIVE;
    }
}
