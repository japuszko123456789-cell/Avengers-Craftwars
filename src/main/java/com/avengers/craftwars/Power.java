package com.avengers.craftwars;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Who currently has the spider power. Saved with the player and kept after death. */
public final class Power {
    private static final String KEY = "avengerscraftwars_spider";

    public static boolean has(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(KEY);
    }

    public static void set(Player player, boolean value) {
        CompoundTag saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        saved.putBoolean(KEY, value);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
    }

    public static boolean touchingWall(Player player) {
        // Shrunk vertically so floors and ceilings do not count as walls
        return !player.level().noCollision(player, player.getBoundingBox().inflate(0.08, -0.1, 0.08));
    }

    public static boolean climbing(Player player) {
        return has(player) && !player.onGround() && !player.isInWater() && !player.isPassenger()
                && !player.getAbilities().flying && !player.isFallFlying() && touchingWall(player);
    }
}
