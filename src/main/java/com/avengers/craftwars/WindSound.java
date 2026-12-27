package com.avengers.craftwars;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** Wind that gets louder and higher the faster you swing. */
public class WindSound extends AbstractTickableSoundInstance {
    private final LocalPlayer player;

    public WindSound(LocalPlayer player) {
        super(Sounds.WIND.get(), SoundSource.PLAYERS, player.getRandom());
        this.player = player;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.05f;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        x = player.getX();
        y = player.getY();
        z = player.getZ();
        boolean swinging = ClientData.SWINGS.containsKey(player.getUUID());
        float speed = (float) player.getDeltaMovement().length();
        float target = swinging ? Mth.clamp(speed * 0.7f, 0.05f, 1f) : 0;
        volume += (target - volume) * 0.2f;
        pitch = 0.8f + Mth.clamp(speed * 0.35f, 0, 0.7f);
        if (player.isRemoved() || (!swinging && volume < 0.03f)) stop();
    }
}
