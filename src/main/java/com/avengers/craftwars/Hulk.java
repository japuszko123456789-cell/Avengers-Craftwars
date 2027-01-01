package com.avengers.craftwars;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;

import java.util.*;

/**
 * The Hulk: an anger meter that fills when he is hurt. Full, he turns big ("suit on"), and as the
 * meter drains back to nothing he turns into himself again.
 */
public final class Hulk {
    public static final int ANIM_UP = 17, ANIM_DOWN = 18, ANIM_SMASH = 19, ANIM_CLAP = 20, ANIM_HOLD = 21,
            ANIM_TOSS = 22, ANIM_LEAP = 23;
    public static final float FULL = 100, SCALE = 1.45f;

    private static final class Rage {
        float anger;
        int calm; // ticks since something last made him angrier
        int sent = -1;
        int time; // ticks spent big
        int strike, strikeAge; // the anim of a blow on its way
        LivingEntity held;
        int heldAge;
        boolean leaping;
        int leapAge;
    }

    private static final class Thrown {
        ServerPlayer by;
        LivingEntity target;
        int age;
    }

    private static final Map<UUID, Rage> RAGE = new HashMap<>();
    private static final List<Thrown> THROWN = new ArrayList<>();

    private record Boost(Attribute attribute, UUID id, double amount) {}

    private static Boost[] boosts() { // netherite armour, and fists to match
        return new Boost[]{
                boost(Attributes.MAX_HEALTH, 8, 20), // a second row of hearts
                boost(Attributes.ARMOR, 1, 20), boost(Attributes.ARMOR_TOUGHNESS, 2, 12),
                boost(Attributes.KNOCKBACK_RESISTANCE, 3, 0.4), boost(Attributes.ATTACK_DAMAGE, 4, 10),
                boost(Attributes.ATTACK_KNOCKBACK, 5, 1), boost(Attributes.MOVEMENT_SPEED, 6, 0.02),
                boost(ForgeMod.STEP_HEIGHT_ADDITION.get(), 7, 0.6)};
    }

    private static Boost boost(Attribute attribute, int n, double amount) {
        return new Boost(attribute, new UUID(0x41766348756C6BL, n), amount);
    }

    /** Big and green right now. */
    public static boolean big(Player p) {
        return Power.isHulk(p) && Power.suited(p);
    }

    static boolean holding(Entity e) {
        for (Rage r : RAGE.values()) if (r.held == e) return true;
        return false;
    }

    static void reset() {
        RAGE.clear();
        THROWN.clear();
    }

    /** Back to yourself with a calm mind: death, login, logout or a change of power. */
    static void stop(ServerPlayer p) {
        RAGE.remove(p.getUUID());
        strip(p);
        if (big(p)) {
            Power.setFlags(p, Power.flags(p) | Power.SUIT_OFF);
            Network.sync(p);
        }
        p.refreshDimensions();
    }

    private static void strip(ServerPlayer p) {
        for (Boost b : boosts()) {
            AttributeInstance a = p.getAttribute(b.attribute());
            if (a != null && a.getModifier(b.id()) != null) a.removeModifier(b.id());
        }
        if (p.getHealth() > p.getMaxHealth()) p.setHealth(p.getMaxHealth());
    }

    private static void empower(ServerPlayer p) {
        for (Boost b : boosts()) {
            AttributeInstance a = p.getAttribute(b.attribute());
            if (a != null && a.getModifier(b.id()) == null) {
                a.addTransientModifier(new AttributeModifier(b.id(), "Hulk", b.amount(), AttributeModifier.Operation.ADDITION));
            }
        }
    }

    static void anger(ServerPlayer p, float amount) {
        if (!Power.isHulk(p) || !p.isAlive() || p.isCreative() && amount < 0 || p.isSpectator()) return;
        Rage r = RAGE.computeIfAbsent(p.getUUID(), k -> new Rage());
        if (big(p)) amount = Math.min(2, amount * 0.4f); // once big, anger only tops up a little
        r.anger = Math.min(FULL, r.anger + amount);
        r.calm = 0;
    }

    private static void transform(ServerPlayer p, Rage r) {
        r.anger = FULL;
        r.time = 0;
        Power.setFlags(p, Power.flags(p) & ~Power.SUIT_OFF);
        Network.sync(p);
        p.stopRiding();
        p.refreshDimensions();
        empower(p);
        dropArmour(p);
        p.heal(20);
        Network.around(p, new Network.Anim(p.getId(), ANIM_UP, 40));
        sound(p, SoundEvents.RAVAGER_ROAR, 1.2f, 0.7f);
        sound(p, SoundEvents.ZOMBIE_VILLAGER_CONVERTED, 0.7f, 0.6f);
        strike(p, p.position(), 5, 2, 1.2, 0.35, null);
        p.serverLevel().sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 1, p.getZ(), 6, 0.8, 0.8, 0.8, 0);
        debris(p.serverLevel(), p.position(), 2.5);
        p.displayClientMessage(Component.literal("HULK SMASH!"), true);
    }

    private static void revert(ServerPlayer p, Rage r) {
        r.held = null;
        r.leaping = false;
        Power.setFlags(p, Power.flags(p) | Power.SUIT_OFF);
        Network.sync(p);
        strip(p);
        p.refreshDimensions();
        Network.around(p, new Network.Anim(p.getId(), ANIM_DOWN, 24));
        sound(p, SoundEvents.ZOMBIE_VILLAGER_CURE, 0.5f, 1.4f);
        p.displayClientMessage(Component.literal("You calm down"), true);
    }

    private static void dropArmour(ServerPlayer p) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.ARMOR) continue;
            ItemStack stack = p.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            p.setItemSlot(slot, ItemStack.EMPTY);
            ItemEntity item = p.drop(stack, false, true);
            if (item != null) item.setPickUpDelay(40);
            sound(p, SoundEvents.ITEM_BREAK, 0.8f, 0.8f);
        }
    }

    static boolean use(ServerPlayer p, Ability ability) {
        if (!big(p)) return false;
        Rage r = RAGE.computeIfAbsent(p.getUUID(), k -> new Rage());
        return switch (ability) {
            case SMASH -> windUp(p, r, ANIM_SMASH, 18);
            case CLAP -> windUp(p, r, ANIM_CLAP, 16);
            case LEAP -> leap(p, r);
            case THROW -> grabOrThrow(p, r);
            default -> false;
        };
    }

    private static boolean windUp(ServerPlayer p, Rage r, int anim, int ticks) {
        if (r.strike != 0 || r.held != null) return false;
        r.strike = anim;
        r.strikeAge = 0;
        Network.around(p, new Network.Anim(p.getId(), anim, ticks));
        sound(p, SoundEvents.RAVAGER_ATTACK, 1f, 0.7f);
        return true;
    }

    private static boolean leap(ServerPlayer p, Rage r) {
        if (p.isPassenger() || r.held != null) return false;
        if (r.leaping || !p.onGround() && !p.isInWater()) { // one jump at a time: no flying
            p.displayClientMessage(Component.literal("Land first"), true);
            return false;
        }
        Vec3 look = p.getLookAngle();
        p.setDeltaMovement(look.x * 1.9, Math.max(0.75, look.y * 1.6 + 0.55), look.z * 1.9);
        p.hurtMarked = true;
        r.leaping = true;
        r.leapAge = 0;
        Network.around(p, new Network.Anim(p.getId(), ANIM_LEAP, 20));
        debris(p.serverLevel(), p.position(), 1.2);
        sound(p, SoundEvents.RAVAGER_STEP, 1.5f, 0.6f);
        return true;
    }

    private static boolean grabOrThrow(ServerPlayer p, Rage r) {
        if (r.held != null) {
            toss(p, r);
            return false;
        }
        LivingEntity target = Abilities.aim(p, 7);
        if (target == null || target instanceof EnderDragon || target instanceof WitherBoss
                || target instanceof ArmorStand || target.getBbWidth() > 2.5f) {
            p.displayClientMessage(Component.literal("Aim at something close enough to grab"), true);
            return false;
        }
        target.stopRiding();
        r.held = target;
        r.heldAge = 0;
        Network.around(p, new Network.Anim(p.getId(), ANIM_HOLD, 100));
        sound(p, SoundEvents.RAVAGER_ATTACK, 1f, 0.9f);
        p.displayClientMessage(Component.literal("Press again to throw"), true);
        return false; // the cooldown starts when you let go
    }

    private static void toss(ServerPlayer p, Rage r) {
        LivingEntity t = r.held;
        r.held = null;
        Vec3 look = p.getLookAngle();
        t.setDeltaMovement(look.scale(2.3).add(0, 0.3, 0));
        t.hurtMarked = true;
        Thrown thrown = new Thrown();
        thrown.by = p;
        thrown.target = t;
        THROWN.add(thrown);
        Network.around(p, new Network.Anim(p.getId(), ANIM_TOSS, 10));
        sound(p, SoundEvents.PLAYER_ATTACK_SWEEP, 1f, 0.6f);
        Abilities.cooldown(p, Ability.THROW, Ability.THROW.cooldown);
    }

    /** Hurts and shoves what is around a spot; with a direction, only what is in front of him. */
    private static void strike(ServerPlayer p, Vec3 at, double radius, float damage, double shove, double lift,
                               Vec3 facing) {
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class,
                p.getBoundingBox().move(at.subtract(p.position())).inflate(radius))) {
            if (e == p || e instanceof ArmorStand || !e.isAlive()) continue;
            Vec3 away = e.position().subtract(at);
            if (away.length() > radius + e.getBbWidth() / 2) continue;
            Vec3 flat = away.multiply(1, 0, 1).normalize();
            if (facing != null && flat.dot(facing) < 0.5) continue;
            e.invulnerableTime = 0;
            if (!e.hurt(p.damageSources().playerAttack(p), damage)) continue;
            e.setDeltaMovement(flat.x * shove, lift, flat.z * shove);
            e.hurtMarked = true;
        }
    }

    private static void debris(ServerLevel level, Vec3 at, double radius) {
        BlockState ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (ground.isAir()) return;
        var dust = new BlockParticleOption(ParticleTypes.BLOCK, ground);
        for (int i = 0; i < 40; i++) {
            double a = i * Math.PI / 20;
            level.sendParticles(dust, at.x + Math.cos(a) * radius, at.y + 0.1, at.z + Math.sin(a) * radius,
                    4, 0.15, 0.1, 0.15, 0.2);
        }
    }

    private static void land(ServerPlayer p, int anim) {
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        if (anim == ANIM_SMASH) {
            Vec3 at = p.position().add(look.scale(1.5));
            strike(p, at, 6, 20, 1.0, 0.75, null);
            debris(p.serverLevel(), at, 2);
            debris(p.serverLevel(), at, 4.5);
            p.serverLevel().sendParticles(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 8, 1.5, 0.2, 1.5, 0);
            sound(p, SoundEvents.GENERIC_EXPLODE, 0.9f, 0.7f);
        } else { // a clap that throws the air itself
            strike(p, p.position(), 13, 9, 2.4, 0.55, look);
            for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(13))) {
                if (e != p && e.position().subtract(p.position()).normalize().dot(look) > 0.5) {
                    e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 2));
                }
            }
            for (Projectile shot : p.serverLevel().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(9))) {
                if (shot.getOwner() != p) {
                    shot.setDeltaMovement(look.scale(1.5));
                    shot.hurtMarked = true;
                }
            }
            for (int far = 2; far <= 12; far += 2) {
                Vec3 side = new Vec3(-look.z, 0, look.x);
                for (double k = -0.6; k <= 0.6; k += 0.3) {
                    Vec3 at = p.position().add(look.scale(far)).add(side.scale(k * far)).add(0, 1.4, 0);
                    p.serverLevel().sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 2, 0.2, 0.4, 0.2, 0.05);
                }
            }
            Vec3 hands = p.position().add(look).add(0, 1.8, 0);
            p.serverLevel().sendParticles(ParticleTypes.EXPLOSION, hands.x, hands.y, hands.z, 1, 0, 0, 0, 0);
            sound(p, SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, 1.5f, 0.6f);
            sound(p, SoundEvents.GENERIC_EXPLODE, 0.5f, 1.5f);
        }
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!Power.isHulk(p)) {
                if (RAGE.remove(p.getUUID()) != null) strip(p);
                continue;
            }
            if (!p.isAlive() || p.isSpectator()) continue;
            Rage r = RAGE.computeIfAbsent(p.getUUID(), k -> new Rage());
            r.calm++;
            boolean bad = p.getActiveEffects().stream()
                    .anyMatch(e -> e.getEffect().getCategory() == MobEffectCategory.HARMFUL);
            if (bad) r.anger = Math.min(FULL, r.anger + (big(p) ? 0.01f : 0.12f));
            if (!big(p)) {
                if (r.anger >= FULL) transform(p, r);
                else if (!bad && r.calm > 100) r.anger = Math.max(0, r.anger - 0.1f);
            } else {
                empower(p);
                dropArmour(p);
                // steady for 20 seconds, then he tires faster the longer he stays big
                r.anger = Math.max(0, r.anger - 0.05f - Math.max(0, ++r.time - 400) * 0.00006f);
                if (r.anger <= 0) revert(p, r);
                else act(p, r);
            }
            int shown = (int) Math.ceil(r.anger * 10); // tenths, so the bar glides
            if (shown != r.sent || p.tickCount % 40 == 0) {
                r.sent = shown;
                Network.to(p, new Network.Anger(shown));
            }
        }
        for (Iterator<Thrown> it = THROWN.iterator(); it.hasNext(); ) {
            Thrown thrown = it.next();
            LivingEntity t = thrown.target;
            if (!t.isAlive() || t.level() != thrown.by.level()) {
                it.remove();
                continue;
            }
            if (++thrown.age < 4 || !(t.onGround() || t.horizontalCollision || t.isInWater() || thrown.age > 60)) continue;
            it.remove();
            strike(thrown.by, t.position(), 3, 8, 0.8, 0.4, null);
            debris(thrown.by.serverLevel(), t.position(), 1.5);
            thrown.by.serverLevel().sendParticles(ParticleTypes.EXPLOSION, t.getX(), t.getY() + 0.5, t.getZ(), 3, 0.5, 0.2, 0.5, 0);
            thrown.by.serverLevel().playSound(null, t.blockPosition(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 1.1f);
        }
    }

    private static void act(ServerPlayer p, Rage r) {
        if (r.strike != 0 && ++r.strikeAge >= (r.strike == ANIM_SMASH ? 9 : 7)) {
            int anim = r.strike;
            r.strike = 0;
            land(p, anim);
        }
        if (r.leaping) {
            p.fallDistance = 0;
            if (++r.leapAge > 6 && (p.onGround() || p.isInWater())) {
                r.leaping = false;
                strike(p, p.position(), 4.5, 9, 1.1, 0.55, null);
                debris(p.serverLevel(), p.position(), 2.5);
                sound(p, SoundEvents.GENERIC_EXPLODE, 0.8f, 0.8f);
            } else if (r.leapAge > 200) r.leaping = false;
        }
        LivingEntity t = r.held;
        if (t == null) return;
        if (!t.isAlive() || t.level() != p.level() || t.distanceTo(p) > 16) {
            r.held = null;
            Abilities.cooldown(p, Ability.THROW, 40);
            return;
        }
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 up = p.position().add(look.scale(0.3)).add(0, p.getBbHeight() + 0.15, 0);
        t.teleportTo(up.x, up.y, up.z);
        t.setDeltaMovement(Vec3.ZERO);
        t.fallDistance = 0;
        if (++r.heldAge >= 100) toss(p, r);
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.serverLevel().playSound(null, p.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
