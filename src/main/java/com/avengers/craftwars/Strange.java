package com.avengers.craftwars;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.*;

/** Doctor Strange on the server: cloak, shield, whip and the sling ring portal. */
public final class Strange {
    public static final int ANIM_WHIP = 13, ANIM_SHIELD = 14, ANIM_PORTAL = 15;
    public static final int SHIELD_TICKS = 100, WHIP_TICKS = 40, PORTAL_TICKS = 200, FAIL_COOLDOWN = 200;
    private static final DustParticleOptions ORANGE = new DustParticleOptions(new Vector3f(1f, 0.55f, 0.08f), 0.8f);
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1f, 0.82f, 0.35f), 0.6f);

    private static final Set<UUID> FLYING = new HashSet<>();
    private static final Map<UUID, Integer> SHIELDS = new HashMap<>();
    private static final Map<UUID, Long> PLAYING = new HashMap<>(); // minigame open until this tick
    private static final Map<UUID, Whip> WHIPS = new HashMap<>();
    private static final Map<UUID, Portal> PORTALS = new HashMap<>();

    private static final class Whip {
        LivingEntity target;
        int age;
    }

    private static final class Portal {
        ServerLevel level;
        Vec3 at, normal, to;
        int age;
    }

    static void reset() {
        FLYING.clear();
        SHIELDS.clear();
        PLAYING.clear();
        WHIPS.clear();
        PORTALS.clear();
    }

    /** Ends everything this player has going, for death, logout or a change of power. */
    static void stop(ServerPlayer p) {
        land(p);
        SHIELDS.remove(p.getUUID());
        PLAYING.remove(p.getUUID());
        WHIPS.remove(p.getUUID());
        PORTALS.remove(p.getUUID());
    }

    static boolean use(ServerPlayer p, Ability ability) {
        return switch (ability) {
            case LEVITATE -> levitate(p);
            case SHIELD -> shield(p);
            case WHIP -> whip(p);
            case PORTAL -> startGame(p);
            default -> false;
        };
    }

    private static boolean levitate(ServerPlayer p) {
        if (FLYING.contains(p.getUUID())) {
            land(p);
            return true;
        }
        if (p.isPassenger() || p.isInWater()) return false;
        FLYING.add(p.getUUID());
        p.getAbilities().mayfly = true;
        p.getAbilities().flying = true;
        p.onUpdateAbilities();
        p.setDeltaMovement(p.getDeltaMovement().add(0, 0.45, 0));
        p.hurtMarked = true;
        sound(p, SoundEvents.ARMOR_EQUIP_ELYTRA, 1f, 0.8f);
        return true;
    }

    private static void land(ServerPlayer p) {
        if (!FLYING.remove(p.getUUID()) || p.isCreative() || p.isSpectator()) return;
        p.getAbilities().mayfly = false;
        p.getAbilities().flying = false;
        p.onUpdateAbilities();
    }

    private static boolean shield(ServerPlayer p) {
        SHIELDS.put(p.getUUID(), SHIELD_TICKS);
        Network.around(p, new Network.Anim(p.getId(), ANIM_SHIELD, SHIELD_TICKS));
        sound(p, SoundEvents.BEACON_ACTIVATE, 0.6f, 1.8f);
        return true;
    }

    /** True if the shield is up and whatever this is comes from in front. */
    static boolean blocks(ServerPlayer p, Entity direct, Vec3 from) {
        if (!SHIELDS.containsKey(p.getUUID()) || from == null) return false;
        Vec3 towards = from.subtract(p.position()).multiply(1, 0, 1);
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        if (towards.lengthSqr() > 1.0E-4 && towards.normalize().dot(look) < 0) return false;
        if (direct instanceof LivingEntity attacker && attacker != p) {
            attacker.knockback(0.8, -look.x, -look.z);
        }
        sound(p, SoundEvents.AMETHYST_BLOCK_HIT, 1f, 0.7f);
        return true;
    }

    private static boolean whip(ServerPlayer p) {
        LivingEntity target = Abilities.aim(p, 16);
        if (target == null) {
            say(p, "Aim at a target");
            return false;
        }
        Whip w = new Whip();
        w.target = target;
        WHIPS.put(p.getUUID(), w);
        target.hurt(p.damageSources().playerAttack(p), 4f);
        Network.around(p, new Network.Anim(p.getId(), ANIM_WHIP, WHIP_TICKS));
        sound(p, SoundEvents.TRIDENT_RIPTIDE_1, 0.5f, 1.7f);
        return true;
    }

    private static boolean startGame(ServerPlayer p) {
        long now = p.server.getTickCount();
        if (PLAYING.getOrDefault(p.getUUID(), 0L) > now || PORTALS.containsKey(p.getUUID())) return false;
        // keys that no ability or basic Minecraft action uses, so a late press does nothing
        List<Character> pool = new ArrayList<>();
        for (char c : "JKUIOYXB".toCharArray()) pool.add(c);
        Collections.shuffle(pool);
        StringBuilder keys = new StringBuilder();
        for (int i = 0; i < 4; i++) keys.append(pool.get(i));
        PLAYING.put(p.getUUID(), now + 400);
        Network.to(p, new Network.PortalGame(keys.toString()));
        return false; // the cooldown starts when the minigame ends
    }

    static void result(ServerPlayer p, boolean won) {
        Long until = PLAYING.remove(p.getUUID());
        if (until == null || !p.isAlive() || !Power.isStrange(p)) return;
        if (!won || p.server.getTickCount() > until) {
            say(p, "The portal fizzles out");
            sound(p, SoundEvents.FIRE_EXTINGUISH, 0.6f, 1.4f);
            Abilities.cooldown(p, Ability.PORTAL, FAIL_COOLDOWN);
            return;
        }
        Vec3 to = destination(p.serverLevel(), p.position(), p);
        if (to == null) {
            say(p, "No safe place found, try again");
            Abilities.cooldown(p, Ability.PORTAL, 20);
            return;
        }
        Portal portal = new Portal();
        portal.level = p.serverLevel();
        portal.normal = Vec3.directionFromRotation(0, p.getYRot());
        portal.at = p.position().add(portal.normal.scale(2.5)).add(0, 1.2, 0);
        portal.to = to;
        PORTALS.put(p.getUUID(), portal);
        Network.around(p, new Network.Anim(p.getId(), ANIM_PORTAL, 30));
        sound(p, SoundEvents.PORTAL_TRIGGER, 0.35f, 1.6f);
        say(p, "Portal open: walk through it");
        Abilities.cooldown(p, Ability.PORTAL, Ability.PORTAL.cooldown);
    }

    /** A dry spot to stand on, 1000 to 1500 blocks away in a random direction. */
    private static Vec3 destination(ServerLevel level, Vec3 from, ServerPlayer p) {
        var random = p.getRandom();
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2, far = 1010 + random.nextDouble() * 480;
            int x = (int) Math.floor(from.x + Math.cos(angle) * far), z = (int) Math.floor(from.z + Math.sin(angle) * far);
            if (!level.getWorldBorder().isWithinBounds(new BlockPos(x, 64, z))) continue;
            level.getChunk(x >> 4, z >> 4); // generate it so we can look at the ground
            if (level.dimensionType().hasCeiling()) {
                for (int y = 100; y > level.getMinBuildHeight() + 1; y--) {
                    BlockPos at = new BlockPos(x, y, z);
                    if (standable(level, at)) return Vec3.atBottomCenterOf(at);
                }
            } else {
                BlockPos at = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (standable(level, at)) return Vec3.atBottomCenterOf(at);
            }
        }
        return null;
    }

    private static boolean standable(ServerLevel level, BlockPos at) {
        var ground = level.getBlockState(at.below());
        return ground.isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)
                && !ground.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                && level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty()
                && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
                && level.getFluidState(at.above()).isEmpty();
    }

    static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            UUID id = p.getUUID();
            if (FLYING.contains(id)) {
                if (p.isInWater() || p.onGround() && !p.getAbilities().flying) land(p);
                else p.fallDistance = 0;
            }
            Integer shield = SHIELDS.get(id);
            if (shield != null) {
                if (shield <= 0) SHIELDS.remove(id);
                else {
                    SHIELDS.put(id, shield - 1);
                    if (shield % 3 == 0) drawShield(p, SHIELD_TICKS - shield);
                }
            }
            Whip whip = WHIPS.get(id);
            if (whip != null && !drawWhip(p, whip)) WHIPS.remove(id);
        }
        for (Iterator<Portal> it = PORTALS.values().iterator(); it.hasNext(); ) {
            Portal portal = it.next();
            if (portal.age++ > PORTAL_TICKS) {
                it.remove();
                continue;
            }
            if (portal.age % 2 == 0) drawPortal(portal);
            if (portal.age < 10) continue; // let it open before it takes anyone
            for (ServerPlayer p : new ArrayList<>(portal.level.players())) {
                if (p.isSpectator() || p.getBoundingBox().getCenter().distanceTo(portal.at) > 1.2) continue;
                portal.level.getChunk((int) Math.floor(portal.to.x) >> 4, (int) Math.floor(portal.to.z) >> 4);
                p.teleportTo(portal.level, portal.to.x, portal.to.y, portal.to.z, p.getYRot(), p.getXRot());
                p.setDeltaMovement(Vec3.ZERO);
                p.fallDistance = 0;
                sound(p, SoundEvents.ENDERMAN_TELEPORT, 0.7f, 0.8f);
            }
        }
    }

    private static void drawShield(ServerPlayer p, int age) {
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 side = new Vec3(-look.z, 0, look.x);
        Vec3 middle = p.position().add(0, 1.0, 0).add(look.scale(1.5));
        double spin = age * 0.07;
        for (int i = 0; i < 28; i++) {
            double a = spin + i * Math.PI * 2 / 28;
            dot(p.serverLevel(), middle.add(side.scale(Math.cos(a) * 1.15)).add(0, Math.sin(a) * 1.15, 0), ORANGE);
        }
        for (int i = 0; i < 4; i++) { // the turning square inside
            double a = -spin + i * Math.PI / 2, b = a + Math.PI / 2;
            Vec3 from = side.scale(Math.cos(a)).add(0, Math.sin(a), 0), to = side.scale(Math.cos(b)).add(0, Math.sin(b), 0);
            for (int k = 0; k < 6; k++) dot(p.serverLevel(), middle.add(from.lerp(to, k / 6.0).scale(0.8)), GOLD);
        }
    }

    private static boolean drawWhip(ServerPlayer p, Whip w) {
        LivingEntity t = w.target;
        if (!p.isAlive() || !t.isAlive() || t.level() != p.level() || t.distanceTo(p) > 24) return false;
        Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
        Vec3 hand = p.position().add(0, 1.2, 0).add(look.scale(0.6)).add(-look.z * 0.35, 0, look.x * 0.35);
        Vec3 end = t.getBoundingBox().getCenter();
        int points = (int) (hand.distanceTo(end) * 4) + 1;
        for (int i = 0; i <= points; i++) {
            double k = i / (double) points;
            double wave = Math.sin(k * 9 - w.age * 0.8) * 0.18 * Math.sin(k * Math.PI);
            dot(p.serverLevel(), hand.lerp(end, k).add(0, wave, 0), ORANGE);
        }
        boolean big = t.getBbWidth() > 2.5f; // too heavy to drag
        if (!big) {
            t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 6));
            Vec3 spot = p.position().add(look.scale(2.8));
            Vec3 pull = spot.subtract(t.position()).scale(0.18);
            t.setDeltaMovement(pull.x, Math.max(-0.4, Math.min(0.5, pull.y + 0.08)), pull.z);
            t.hurtMarked = true;
            t.fallDistance = 0;
        }
        if (++w.age < WHIP_TICKS) return true;
        t.invulnerableTime = 0;
        t.hurt(p.damageSources().playerAttack(p), 6f);
        if (!big) {
            t.setDeltaMovement(look.x * 1.1, 0.45, look.z * 1.1);
            t.hurtMarked = true;
        }
        return false;
    }

    private static void drawPortal(Portal portal) {
        Vec3 side = new Vec3(-portal.normal.z, 0, portal.normal.x);
        double open = Math.min(1, portal.age / 16.0);
        for (int i = 0; i < 48; i++) {
            double a = portal.age * 0.12 + i * Math.PI * 2 / 48;
            double r = 1.35 * open;
            dot(portal.level, portal.at.add(side.scale(Math.cos(a) * r)).add(0, Math.sin(a) * r, 0), ORANGE);
            if (i % 3 == 0) {
                double b = -a * 1.7;
                dot(portal.level, portal.at.add(side.scale(Math.cos(b) * r * 1.12)).add(0, Math.sin(b) * r * 1.12, 0), GOLD);
            }
        }
    }

    private static void dot(ServerLevel level, Vec3 at, DustParticleOptions colour) {
        level.sendParticles(colour, at.x, at.y, at.z, 1, 0, 0, 0, 0);
    }

    private static void say(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), true);
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.serverLevel().playSound(null, p.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
