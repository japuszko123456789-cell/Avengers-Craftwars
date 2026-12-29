package com.avengers.craftwars;

import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/** The roar or the crackle of the thrusters, following whoever is flying. */
public class JetSound extends AbstractTickableSoundInstance {
    private final Player player;
    private final boolean crackle;

    public JetSound(Player player, SoundEvent sound, boolean crackle) {
        super(sound, SoundSource.PLAYERS, player.getRandom());
        this.player = player;
        this.crackle = crackle;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.05f;
        this.x = player.getX();
        this.y = player.getY();
        this.z = player.getZ();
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
        boolean on = Power.flying(player) && !player.isRemoved();
        float speed = (float) player.position().distanceTo(new net.minecraft.world.phys.Vec3(player.xo, player.yo, player.zo));
        float target = !on ? 0 : player.onGround() ? 0.08f
                : crackle ? 0.8f : 0.14f + Mth.clamp(speed * 0.45f, 0, 0.6f);
        volume += (target - volume) * 0.2f;
        pitch = crackle ? 0.8f + Mth.clamp(speed * 0.2f, 0, 0.3f) : 1.1f + Mth.clamp(speed * 0.4f, 0, 0.6f);
        if (!on && volume < 0.03f) stop();
    }
}
