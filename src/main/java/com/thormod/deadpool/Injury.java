package com.thormod.deadpool;

/**
 * What a lethal hit does. Mob entries are named after the mob's registry id. Every injury is a
 * scene of {@code scene} ticks followed by regeneration.
 */
public enum Injury {
    NONE(0, Move.KNOCK, 0, 0, 0),
    // hostile mobs
    ZOMBIE(Parts.RIGHT_ARM, Move.TUG, 56, 46, 0.9F),
    HUSK(Parts.LEGS, Move.MELT, 50, 44, 0.9F),
    DROWNED(Parts.LEFT_ARM, Move.TUG, 56, 46, 0.9F),
    ZOMBIE_VILLAGER(Parts.LEFT_ARM, Move.TUG, 56, 46, 0.9F),
    SKELETON(Parts.RIGHT_LEG, Move.SHOT, 40, 30, 0),
    STRAY(0, Move.FREEZE, 40, 0, 0),
    WITHER_SKELETON(Parts.LEFT_ARM | Parts.LEFT_LEG, Move.CHOP, 46, 34, 1.1F),
    CREEPER(Parts.ALL, Move.POP, 12, 2, 0),
    SPIDER(Parts.LEFT_LEG, Move.DRAG, 52, 42, 1.3F),
    CAVE_SPIDER(0, Move.DIZZY, 40, 0, 1.1F),
    ENDERMAN(Parts.ALL, Move.HEAD_PULL, 56, 42, 1.7F),
    PHANTOM(Parts.ALL, Move.HEAD_THROW, 56, 40, 0.7F),
    SLIME(Parts.ALL, Move.SWALLOW, 66, 50, 1.6F),
    MAGMA_CUBE(Parts.ALL, Move.SWALLOW, 66, 50, 1.6F),
    WITCH(Parts.LEGS, Move.MELT, 50, 44, 0),
    VINDICATOR(Parts.RIGHT_ARM, Move.CHOP, 46, 34, 1.1F),
    PILLAGER(Parts.LEFT_ARM, Move.SHOT, 40, 30, 0),
    EVOKER(Parts.LEGS, Move.TOSS, 44, 30, 0),
    VEX(Parts.RIGHT_ARM, Move.SWARM, 44, 36, 0.8F),
    RAVAGER(0, Move.SQUISH, 32, 0, 2.0F),
    HOGLIN(Parts.LEGS, Move.TOSS, 44, 30, 1.6F),
    ZOGLIN(Parts.ALL, Move.TOSS, 44, 30, 1.6F),
    PIGLIN(Parts.LEFT_ARM, Move.TUG, 56, 46, 0.9F),
    ZOMBIFIED_PIGLIN(Parts.RIGHT_ARM, Move.CHOP, 46, 34, 1.1F),
    PIGLIN_BRUTE(Parts.ARMS, Move.COLLAR, 80, 46, 0.75F),
    BLAZE(0, Move.ROAST, 40, 0, 0),
    GHAST(Parts.ALL, Move.POP, 12, 2, 0),
    GUARDIAN(0, Move.ZAP, 40, 0, 0),
    ELDER_GUARDIAN(0, Move.DIZZY, 48, 0, 0),
    SHULKER(Parts.LEGS, Move.LEVITATE, 60, 48, 0),
    SILVERFISH(Parts.RIGHT_LEG, Move.SWARM, 44, 36, 0.7F),
    ENDERMITE(Parts.LEFT_LEG, Move.SWARM, 44, 36, 0.7F),
    WARDEN(Parts.ARMS, Move.TOSS, 44, 30, 0),
    WITHER(Parts.LEFT_ARM | Parts.LEFT_LEG, Move.ROAST, 44, 34, 0),
    ENDER_DRAGON(0, Move.TOSS, 44, 0, 0),
    IRON_GOLEM(Parts.LEGS, Move.HOIST, 72, 56, 1.65F),
    // accidents
    FALL(0, Move.FALL, 14, 0, 0),
    LAVA(Parts.LEGS, Move.MELT, 44, 38, 0),
    FIRE(0, Move.ROAST, 40, 0, 0),
    DROWNING(0, Move.DROWN, 44, 0, 0),
    SUFFOCATION(0, Move.DROWN, 36, 0, 0),
    FREEZING(0, Move.FREEZE, 40, 0, 0),
    LIGHTNING(0, Move.ZAP, 40, 0, 0),
    STARVING(0, Move.DIZZY, 36, 0, 0),
    CACTUS(0, Move.KNOCK, 24, 0, 0),
    EXPLOSION(Parts.ALL, Move.POP, 12, 2, 0),
    OTHER(0, Move.KNOCK, 24, 0, 0);

    public enum Move {
        TUG, CHOP, COLLAR, HOIST, SHOT, DRAG, HEAD_PULL, HEAD_THROW, SWALLOW, TOSS, LEVITATE, SQUISH, SWARM,
        MELT, POP, ROAST, FREEZE, ZAP, DIZZY, DROWN, FALL, KNOCK
    }

    public static final class Parts {
        public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
        public static final int ARMS = RIGHT_ARM | LEFT_ARM;
        public static final int LEGS = RIGHT_LEG | LEFT_LEG;
        /** Every limb. */
        public static final int ALL = ARMS | LEGS;
    }

    public final int parts;
    public final Move move;
    /** Length of the opening scene, and the tick at which the parts come off. */
    public final int scene, pop;
    /** How far in front of the player the attacker is held. 0 leaves it where it stands. */
    public final float reach;

    Injury(int parts, Move move, int scene, int pop, float reach) {
        this.parts = parts;
        this.move = move;
        this.scene = scene;
        this.pop = pop;
        this.reach = reach;
    }

    /** Only the head is left, and the body grows back from it. */
    public boolean headOnly() {
        return move == Move.HEAD_PULL || move == Move.HEAD_THROW || move == Move.SWALLOW;
    }

    /** Cannot even crawl: the body ragdolls. */
    public boolean limp() {
        if (this == NONE || headOnly()) return false;
        return parts == Parts.ALL || move == Move.ZAP || move == Move.DROWN || move == Move.DIZZY
                || move == Move.KNOCK || (move == Move.TOSS && parts == 0);
    }

    public boolean crawls() {
        return this != NONE && (headOnly() || limp() || move == Move.FALL || move == Move.ROAST
                || (parts & Parts.LEGS) == Parts.LEGS || (parts & (Parts.LEFT_ARM | Parts.LEFT_LEG)) == 20);
    }

    public float moveSpeed() {
        if (headOnly() || limp()) return 0;
        if ((parts & Parts.LEGS) != 0 || crawls()) return 0.35F;
        if (move == Move.SQUISH || move == Move.FREEZE) return 0.1F;
        return 0.8F;
    }

    public float reachOr(float fallback) {
        return reach > 0 ? reach : fallback;
    }

    /** Which wording the HUD uses. */
    public String key() {
        if (headOnly()) return "body";
        if (parts == Parts.ALL) return "limbs";
        if (parts == Parts.LEGS) return "legs";
        if (parts == Parts.ARMS) return "arms";
        if (parts == (Parts.LEFT_ARM | Parts.LEFT_LEG)) return "left_side";
        if (parts == Parts.RIGHT_ARM) return "right_arm";
        if (parts == Parts.LEFT_ARM) return "left_arm";
        if (parts == Parts.RIGHT_LEG) return "right_leg";
        if (parts == Parts.LEFT_LEG) return "left_leg";
        return "wounds";
    }

    public boolean lost(int part) {
        return (parts & part) != 0;
    }

    /** The brute takes the second arm a little later. */
    public int popTick(int part) {
        return this == PIGLIN_BRUTE && part == Parts.LEFT_ARM ? pop + 18 : pop;
    }

    public static Injury byOrdinal(int i) {
        return i >= 0 && i < values().length ? values()[i] : NONE;
    }

    /** 0 while fresh, then grows smoothly to 1. Takes regeneration progress. */
    public static float growth(float progress) {
        float t = Math.max(0, Math.min(1, (progress - 0.12F) / 0.88F));
        return t * t * (3 - 2 * t) * 0.35F + t * 0.65F;
    }
}
