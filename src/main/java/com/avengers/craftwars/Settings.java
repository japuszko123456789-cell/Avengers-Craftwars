package com.avengers.craftwars;

import net.minecraftforge.common.ForgeConfigSpec;

/** Your own camera settings, saved in config/avengerscraftwars-client.toml. */
public final class Settings {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue CAMERA_TILT, CAMERA_ROLL;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        CAMERA_TILT = b.comment("Camera leans while swinging").define("cameraTilt", false);
        CAMERA_ROLL = b.comment("Camera rolls and flips with your hero").define("cameraRoll", false);
        SPEC = b.build();
    }
}
