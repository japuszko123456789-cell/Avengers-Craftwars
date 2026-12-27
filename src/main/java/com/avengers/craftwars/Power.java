package com.avengers.craftwars;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Spider power, mask and suit state. Saved with the player and kept after death. */
public final class Power {
    private static final String KEY = "avengerscraftwars_flags";
    public static final int POWERED = 1, MASK_OFF = 2, SUIT_OFF = 4;

    public static int flags(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getInt(KEY);
    }

    public static void setFlags(Player player, int flags) {
        CompoundTag saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        saved.putInt(KEY, flags);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
    }

    public static boolean has(Player player) { return (flags(player) & POWERED) != 0; }
    public static boolean suited(Player player) { return has(player) && (flags(player) & SUIT_OFF) == 0; }
    public static boolean masked(Player player) { return suited(player) && (flags(player) & MASK_OFF) == 0; }

    public static boolean touchingWall(Player player) {
        return !player.level().noCollision(player, player.getBoundingBox().inflate(0.08, -0.1, 0.08));
    }

    public static boolean climbing(Player player) {
        return has(player) && !player.onGround() && !player.isInWater() && !player.isPassenger()
                && !player.getAbilities().flying && !player.isFallFlying() && touchingWall(player);
    }
}
