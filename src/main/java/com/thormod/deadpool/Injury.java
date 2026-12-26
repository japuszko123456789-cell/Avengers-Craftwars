package com.thormod.deadpool;

/**
 * What a lethal hit does. Every injury starts with a scene of {@code scene} ticks (the grab or the
 * accident) and then has the regeneration time, during which the lost parts grow back.
 */
public enum Injury {
    NONE("none", 0, false, 1.0F, 0, 0, 0),
    BROKEN_LEGS("legs", 0, true, 0.35F, 14, 0, 0),
    HALVED("lower_half", Parts.LEGS, true, 0.3F, 64, 50, 1.35F),           // iron golem
    ZOMBIE_BITE("right_arm", Parts.RIGHT_ARM, false, 0.85F, 56, 46, 0.85F),
    SHOT_LEG("right_leg", Parts.RIGHT_LEG, false, 0.35F, 40, 30, 0),       // skeleton, shoots from range
    VENOM_LEG("left_leg", Parts.LEFT_LEG, false, 0.35F, 52, 42, 1.3F),     // spider
    BLOWN_APART("limbs", Parts.ARMS | Parts.LEGS, true, 0.15F, 10, 2, 0),
    HEADLESS("head", Parts.HEAD, false, 0.4F, 58, 48, 1.0F),               // enderman
    MELTED("legs", Parts.LEGS, true, 0.3F, 50, 44, 0),                     // witch
    CHOPPED_ARM("right_arm", Parts.RIGHT_ARM, false, 0.85F, 46, 34, 1.1F), // vindicator
    BOTH_ARMS("arms", Parts.ARMS, false, 0.7F, 80, 46, 0.95F),             // piglin brute
    WITHERED_SIDE("left_side", Parts.LEFT_ARM | Parts.LEFT_LEG, true, 0.3F, 46, 34, 1.3F),
    FLATTENED("body", 0, false, 0.1F, 30, 0, 2.0F),                        // ravager
    BURNED("burns", 0, true, 0.25F, 40, 0, 0),
    LAVA("legs", Parts.LEGS, true, 0.3F, 44, 38, 0),
    DROWNED("lungs", 0, true, 0.1F, 44, 0, 0),
    FROZEN("frozen_body", 0, false, 0.1F, 40, 0, 0),
    SHOCKED("nerves", 0, true, 0.15F, 40, 0, 0),
    SUFFOCATED("breath", 0, true, 0.15F, 36, 0, 0),
    STARVED("strength", 0, true, 0.2F, 36, 0, 0),
    PRICKLED("wounds", 0, false, 0.4F, 30, 0, 0),
    KNOCKED_OUT("wounds", 0, true, 0.1F, 24, 0, 0);

    public static final class Parts {
        public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
        public static final int ARMS = RIGHT_ARM | LEFT_ARM;
        public static final int LEGS = RIGHT_LEG | LEFT_LEG;
    }

    public final String key;
    public final int parts;
    public final boolean crawls;
    public final float moveSpeed;
    /** Length of the opening scene in ticks. */
    public final int scene;
    /** Tick at which the parts come off. */
    public final int pop;
    /** How far in front of the player the attacker is held. 0 means it is left where it stands. */
    public final float reach;

    Injury(String key, int parts, boolean crawls, float moveSpeed, int scene, int pop, float reach) {
        this.key = key;
        this.parts = parts;
        this.crawls = crawls;
        this.moveSpeed = moveSpeed;
        this.scene = scene;
        this.pop = pop;
        this.reach = reach;
    }

    /** Cannot even crawl: the body goes limp. */
    public boolean limp() {
        return this == BLOWN_APART || this == KNOCKED_OUT || this == DROWNED || this == SHOCKED
                || this == SUFFOCATED || this == STARVED;
    }

    public boolean lost(int part) {
        return (parts & part) != 0;
    }

    /** When a given part comes off. The brute takes the second arm a little later. */
    public int popTick(int part) {
        return this == BOTH_ARMS && part == Parts.LEFT_ARM ? pop + 18 : pop;
    }

    public static Injury byOrdinal(int i) {
        return i >= 0 && i < values().length ? values()[i] : NONE;
    }

    /** 0 while the stump is fresh, then grows smoothly to 1. Takes regeneration progress. */
    public static float growth(float progress) {
        float t = Math.max(0, Math.min(1, (progress - 0.12F) / 0.88F));
        return t * t * (3 - 2 * t) * 0.35F + t * 0.65F;
    }
}
