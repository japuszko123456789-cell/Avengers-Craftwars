package com.avengers.craftwars.roster;

import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** A player playing as a character: choosing, switching, equipment and abilities. */
public final class Playable {
    private static final String KEY = "avengerscraftwars_character", GEAR = "CraftwarsGear";
    private static final UUID HEALTH = UUID.fromString("0b7d1c2a-1111-4c55-9a51-52c0a7e10001");
    private static final UUID SPEED = UUID.fromString("0b7d1c2a-1111-4c55-9a51-52c0a7e10002");
    private static final UUID ARMOUR = UUID.fromString("0b7d1c2a-1111-4c55-9a51-52c0a7e10003");
    private static final Map<String, Long> READY = new HashMap<>();
    private static final Set<UUID> FLYING = new HashSet<>();

    static void reset() {
        READY.clear();
        FLYING.clear();
    }

    public static ResourceLocation selected(Player player) {
        String id = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getString(KEY);
        return id.isEmpty() ? null : ResourceLocation.tryParse(id);
    }

    /** Become a character. null goes back to being yourself. */
    public static boolean select(ServerPlayer player, ResourceLocation id) {
        CharacterDef def = Roster.get(id);
        if (id != null && (def == null || !def.selectable)) return false;
        clear(player);
        if (def != null) {
            // the older syringe powers and a roster character never run at once
            com.avengers.craftwars.ServerEvents.removePowers(player);
            save(player, def.id.toString());
            apply(player, def);
            equip(player, def);
            player.setHealth(player.getMaxHealth());
            player.displayClientMessage(Component.literal("You are now " + def.name), true);
        }
        RosterNet.selected(player);
        return true;
    }

    /** Takes away everything the current character gave. */
    public static void clear(ServerPlayer player) {
        boolean had = selected(player) != null;
        Casting.stop(player);
        stopFlying(player);
        save(player, "");
        modifier(player.getAttribute(Attributes.MAX_HEALTH), HEALTH, 0, AttributeModifier.Operation.ADDITION);
        modifier(player.getAttribute(Attributes.MOVEMENT_SPEED), SPEED, 0, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(player.getAttribute(Attributes.ARMOR), ARMOUR, 0, AttributeModifier.Operation.ADDITION);
        stripGear(player);
        if (had) {
            if (player.getHealth() > player.getMaxHealth()) player.setHealth(player.getMaxHealth());
            RosterNet.selected(player);
        }
    }

    private static void save(ServerPlayer player, String id) {
        CompoundTag saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        saved.putString(KEY, id);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
    }

    static void apply(ServerPlayer player, CharacterDef def) {
        modifier(player.getAttribute(Attributes.MAX_HEALTH), HEALTH, def.health - 20, AttributeModifier.Operation.ADDITION);
        modifier(player.getAttribute(Attributes.MOVEMENT_SPEED), SPEED, def.speed - 1, AttributeModifier.Operation.MULTIPLY_TOTAL);
        modifier(player.getAttribute(Attributes.ARMOR), ARMOUR, def.armor, AttributeModifier.Operation.ADDITION);
    }

    private static void modifier(AttributeInstance a, UUID id, double amount, AttributeModifier.Operation op) {
        if (a == null) return;
        a.removeModifier(id);
        if (amount != 0) a.addTransientModifier(new AttributeModifier(id, "character", amount, op));
    }

    static void equip(ServerPlayer player, CharacterDef def) {
        for (JsonObject o : def.equipment) {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(GsonHelper.getAsString(o, "item")));
            if (item == null) continue;
            ItemStack stack = new ItemStack(item);
            stack.getOrCreateTag().putBoolean(GEAR, true);
            if (o.has("name")) stack.setHoverName(Component.literal(GsonHelper.getAsString(o, "name")));
            if (o.has("damage")) stack.getOrCreateTag().putFloat("CraftwarsDamage", GsonHelper.getAsFloat(o, "damage"));
            if (o.has("custom_model_data")) stack.getOrCreateTag().putInt("CustomModelData", GsonHelper.getAsInt(o, "custom_model_data"));
            EquipmentSlot slot = EquipmentSlot.byName(GsonHelper.getAsString(o, "slot", "mainhand"));
            ItemStack old = player.getItemBySlot(slot);
            if (!old.isEmpty()) {
                if (slot == EquipmentSlot.MAINHAND) {
                    if (!player.getInventory().add(stack)) player.drop(stack, false);
                    continue;
                }
                player.setItemSlot(slot, ItemStack.EMPTY);
                if (!player.getInventory().add(old)) player.drop(old, false);
            }
            player.setItemSlot(slot, stack);
        }
    }

    static boolean isGear(ItemStack stack) {
        return stack.hasTag() && stack.getTag().getBoolean(GEAR);
    }

    private static void stripGear(ServerPlayer player) {
        var inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (isGear(inv.getItem(i))) inv.setItem(i, ItemStack.EMPTY);
        }
    }

    static void use(ServerPlayer player, int slot) {
        CharacterDef def = Roster.get(selected(player));
        if (def == null || player.isSpectator() || !player.isAlive() || slot < 0 || slot >= def.skills.size()) return;
        CharacterDef.Skill s = def.skills.get(slot);
        String key = player.getUUID() + ":" + def.id + ":" + s.id;
        long now = player.server.getTickCount();
        long ready = READY.getOrDefault(key, 0L);
        if (now < ready) {
            RosterNet.cooldown(player, slot, (int) (ready - now));
            return;
        }
        if (s.type == AbilityType.FLIGHT) {
            if (FLYING.contains(player.getUUID())) stopFlying(player);
            else if (!player.isInWater()) {
                FLYING.add(player.getUUID());
                player.getAbilities().mayfly = true;
                player.getAbilities().flying = true;
                player.onUpdateAbilities();
                player.setDeltaMovement(player.getDeltaMovement().add(0, 0.4, 0));
                player.hurtMarked = true;
            }
        } else {
            if (Casting.busy(player)) return;
            Casting.start(player, s, new ArrayList<>(), 1, 1, 1);
        }
        READY.put(key, now + s.cooldown);
        RosterNet.cooldown(player, slot, s.cooldown);
    }

    static void tick(ServerPlayer player) {
        if (!FLYING.contains(player.getUUID())) return;
        if (player.isInWater() || !player.isAlive()) stopFlying(player);
        else player.fallDistance = 0;
    }

    private static void stopFlying(ServerPlayer player) {
        if (!FLYING.remove(player.getUUID()) || player.isCreative() || player.isSpectator()) return;
        player.getAbilities().mayfly = false;
        player.getAbilities().flying = false;
        player.onUpdateAbilities();
    }
}
