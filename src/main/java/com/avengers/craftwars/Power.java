package com.avengers.craftwars;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Spider power, mask and suit state. Saved with the player and kept after death. */
public final class Power {
    private static final String KEY = "avengerscraftwars_flags";
    public static final int POWERED = 1, MASK_OFF = 2, SUIT_OFF = 4, FLYING = 8, SUMMONING = 16;
    // for the Hulk, SUIT_OFF means he is himself

    public static int flags(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getInt(KEY);
    }

    public static void setFlags(Player player, int flags) {
        CompoundTag saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        saved.putInt(KEY, flags);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
    }

    public static boolean has(Player player) { return (flags(player) & POWERED) != 0; }

    /** Which hero's powers they have; the number lives above the on/off bits. */
    public static Hero hero(Player player) {
        int id = flags(player) >> 8;
        return id >= 0 && id < Hero.values().length ? Hero.values()[id] : Hero.SPIDERMAN;
    }

    public static boolean isSpider(Player player) { return has(player) && hero(player) == Hero.SPIDERMAN; }
    public static boolean isIron(Player player) { return has(player) && hero(player) == Hero.IRONMAN; }
    public static boolean isStrange(Player player) { return has(player) && hero(player) == Hero.DOCTOR_STRANGE; }
    public static boolean isHulk(Player player) { return has(player) && hero(player) == Hero.HULK; }
    public static boolean isGroot(Player player) { return has(player) && hero(player) == Hero.GROOT; }
    public static boolean flying(Player player) { return isIron(player) && (flags(player) & FLYING) != 0; }
    public static boolean suited(Player player) { return has(player) && (flags(player) & SUIT_OFF) == 0; }
    public static boolean masked(Player player) { return suited(player) && (flags(player) & MASK_OFF) == 0; }

    public static boolean touchingWall(Player player) {
        return !player.level().noCollision(player, player.getBoundingBox().inflate(0.08, -0.1, 0.08));
    }

    private static boolean tallWall(Player player) {
        return wall(player) != null;
    }

    /** The side the climbable wall is on, or null. It must show at least 3 blocks above each other. */
    public static Direction wall(Player player) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            double reach = player.getBbWidth() / 2 + 0.12;
            for (double height : new double[]{0.2, 1.0, 1.7}) {
                BlockPos at = BlockPos.containing(player.getX() + d.getStepX() * reach, player.getY() + height,
                        player.getZ() + d.getStepZ() * reach);
                if (!face(player, at, d)) continue;
                int tall = 1;
                for (int i = 1; i < 3 && face(player, at.above(i), d); i++) tall++;
                for (int i = 1; i < 3 && face(player, at.below(i), d); i++) tall++;
                if (tall >= 3) return d;
            }
        }
        return null;
    }

    /** A block counts as wall only if its side facing the player is open. */
    private static boolean face(Player player, BlockPos pos, Direction towardsWall) {
        return solid(player, pos) && !solid(player, pos.relative(towardsWall.getOpposite()));
    }

    private static boolean solid(Player player, BlockPos pos) {
        return !player.level().getBlockState(pos).getCollisionShape(player.level(), pos).isEmpty();
    }

    public static boolean climbing(Player player) {
        return isSpider(player) && !player.onGround() && !player.isInWater() && !player.isPassenger()
                && !player.getAbilities().flying && !player.isFallFlying() && touchingWall(player) && tallWall(player);
    }
}
