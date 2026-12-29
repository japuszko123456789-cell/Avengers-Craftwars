package com.avengers.craftwars;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class Sounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, CraftwarsMod.ID);

    public static final RegistryObject<SoundEvent> THWIP = add("thwip"), STICK = add("stick"),
            RELEASE = add("release"), WIND = add("wind"), ROLL = add("roll"), SUIT_ON = add("suit_on"),
            SUIT_OFF = add("suit_off"), MASK_ON = add("mask_on"), MASK_OFF = add("mask_off"),
            COCOON = add("cocoon"), BOING = add("boing"), SENSE = add("sense"), SYRINGE = add("syringe"),
            PUNCH = add("punch"), TEAR = add("tear"), SUIT_FLY = add("suit_fly"), SUIT_LOCK = add("suit_lock"),
            THRUST = add("thrust"), BLAST = add("blast"), CHARGE = add("charge"), BEAM = add("beam"),
            SUIT_CLANK = add("suit_clank"), JET = add("jet"), FIRE = add("fire"), BLAST_ZAP = add("blast_zap"),
            LASER = add("laser"), LASER_CUT = add("laser_cut"), LAND_SLAM = add("land_slam"),
            LAND_BOOM = add("land_boom"), SERVO = add("servo"),
            RICOCHET = add("ricochet");

    private static RegistryObject<SoundEvent> add(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(CraftwarsMod.ID, name)));
    }
}
