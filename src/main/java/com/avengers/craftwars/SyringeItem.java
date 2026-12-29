package com.avengers.craftwars;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** A full syringe gives its hero's power and replaces any other one; the empty one takes it out. */
public class SyringeItem extends Item {
    private final boolean empty;
    private final Hero hero;

    public SyringeItem(Properties properties, Hero hero, boolean empty) {
        super(properties);
        this.empty = empty;
        this.hero = hero;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server) {
            String refuse = empty ? (Power.has(server) || com.avengers.craftwars.roster.Playable.selected(server) != null ? null : "There are no powers to remove")
                    : (Power.has(server) && Power.hero(server) == hero ? "You already have " + hero.title + " powers" : null);
            if (refuse != null) {
                server.displayClientMessage(Component.literal(refuse), true);
            } else {
                com.avengers.craftwars.roster.Playable.clear(server); // and stop being a roster character
                ServerEvents.powerless(server); // drop whatever the old power was doing
                Power.setFlags(server, empty ? 0 : Power.POWERED | Power.SUIT_OFF | hero.ordinal() << 8); // suit starts off
                Network.sync(server);
                level.playSound(null, server.blockPosition(), Sounds.SYRINGE.get(), SoundSource.PLAYERS,
                        1f, empty ? 0.7f : 1f);
                server.displayClientMessage(Component.literal(empty ? "Powers removed."
                        : hero.title + " powers ON! Press H for the menu and settings."), true);
                player.getCooldowns().addCooldown(this, 20);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
