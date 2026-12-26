package com.thormod.deadpool;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.thormod.registry.ModRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/** A full syringe gives the healing factor and leaves an empty one; the empty one draws it back. */
public class SyringeItem extends Item {
    private final boolean full;

    public SyringeItem(boolean full) {
        super(new Item.Properties().stacksTo(16).rarity(full ? Rarity.EPIC : Rarity.UNCOMMON));
        this.full = full;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p && DeadpoolManager.hasPowers(p) == full) {
            p.displayClientMessage(Component.translatable(full
                    ? "message.thormod.syringe.have" : "message.thormod.syringe.none"), true);
            return InteractionResultHolder.fail(player.getItemInHand(hand));
        }
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 30;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        if (!(user instanceof ServerPlayer p) || DeadpoolManager.hasPowers(p) == full) return stack;
        DeadpoolManager.setPowers(p, full);
        level.playSound(null, p.blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.PLAYERS, 1, full ? 0.7F : 1.3F);
        ItemStack result = new ItemStack(full ? ModRegistry.EMPTY_SYRINGE.get() : ModRegistry.SERUM.get());
        if (!p.getAbilities().instabuild) stack.shrink(1);
        if (stack.isEmpty()) return result;
        if (!p.getInventory().contains(result) && !p.getInventory().add(result)) p.drop(result, false);
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        String key = full ? "tooltip.thormod.serum." : "tooltip.thormod.empty.";
        tip.add(Component.translatable(key + 1).withStyle(ChatFormatting.RED));
        tip.add(Component.translatable(key + 2).withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            /** First person: turn the needle inward, jab, and work the plunger. */
            @Override
            public boolean applyForgeHandTransform(PoseStack pose, LocalPlayer player, HumanoidArm arm,
                                                   ItemStack held, float partial, float equip, float swing) {
                if (!player.isUsingItem() || player.getUseItem() != held) return false;
                float t = player.getTicksUsingItem() + partial;
                float s = arm == HumanoidArm.RIGHT ? 1 : -1;
                float aim = Math.min(1, t / 8);
                float jab = Math.max(0, Math.min(1, (t - 9) / 4));
                float push = (float) Math.sin(t * 0.8F) * (t > 14 ? 0.012F : 0);
                pose.translate(s * (0.56F - 0.4F * aim - 0.12F * jab), -0.52F + 0.16F * aim - 0.12F * jab + push,
                        -0.72F);
                pose.mulPose(Axis.ZP.rotationDegrees(s * 40 * aim));
                pose.mulPose(Axis.YP.rotationDegrees(s * 25 * aim));
                return true;
            }
        });
    }
}
