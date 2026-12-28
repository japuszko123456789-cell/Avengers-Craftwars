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

/** The full syringe gives the power, the empty one sucks it back out. */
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
            if (Power.has(server) != empty) {
                server.displayClientMessage(Component.literal(empty
                        ? "There are no spider powers to remove" : "You already have spider powers"), true);
            } else {
                Power.setFlags(server, empty ? 0 : Power.POWERED | Power.SUIT_OFF | hero.ordinal() << 8); // suit starts off
                Network.sync(server);
                level.playSound(null, server.blockPosition(), Sounds.SYRINGE.get(), SoundSource.PLAYERS,
                        1f, empty ? 0.7f : 1f);
                server.displayClientMessage(Component.literal(empty
                        ? "Spider powers removed." : "Spider powers ON! Press H for the menu and settings."), true);
                player.getCooldowns().addCooldown(this, 20);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }
}
