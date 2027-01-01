package com.avengers.craftwars;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Groot: a walking tree. His suit key turns him into Groot and back. */
public final class Groot {
    public static final int ANIM_VINE = 24, ANIM_BARK = 25, ANIM_FLIES = 26, ANIM_ROOT = 27;
    public static final int FX_VINE = 0, FX_BARK = 1, FX_FLIES = 2, FX_ROOT = 3;
    public static final float WIDE = 1.1f, TALL = 1.35f;
    public static final double DOME = 3.2;
    private static final int DOME_TICKS = 160, ROOT_TICKS = 100;

    private record Dome(UUID owner, ServerLevel level, Vec3 at, long until) {}
    private record Root(UUID owner, LivingEntity target, Vec3 at, long until) {}

    private static final List<Dome> DOMES = new ArrayList<>();
    private static final List<Root> ROOTS = new ArrayList<>();

    public static boolean big(Player p) {
        return Power.isGroot(p) && Power.suited(p);
    }

    static void reset() {
        DOMES.clear();
        ROOTS.clear();
    }

    static void stop(ServerPlayer p) {
        DOMES.removeIf(d -> d.owner.equals(p.getUUID()));
        ROOTS.removeIf(r -> r.owner.equals(p.getUUID()));
        if (big(p)) {
            Power.setFlags(p, Power.flags(p) | Power.SUIT_OFF);
            Network.sync(p);
        }
        p.refreshDimensions();
    }

    /** The suit key: grow into Groot, or shrink back. */
    static void toggle(ServerPlayer p) {
        boolean grow = !Power.suited(p);
        if (grow) {
            double half = p.getBbWidth() * WIDE / 2;
            AABB tall = new AABB(p.getX() - half, p.getY() + 0.01, p.getZ() - half,
                    p.getX() + half, p.getY() + p.getBbHeight() * TALL, p.getZ() + half);
            if (!p.level().noCollision(p, tall)) {
                say(p, "Not enough room to grow here");
                return;
            }
        }
        Power.setFlags(p, Power.flags(p) ^ Power.SUIT_OFF);
        Network.sync(p);
        p.refreshDimensions();
        sound(p, grow ? SoundEvents.AZALEA_LEAVES_PLACE : SoundEvents.AZALEA_LEAVES_BREAK, 1.2f, 0.7f);
        sound(p, SoundEvents.WOOD_PLACE, 1f, 0.6f);
        bits(p.serverLevel(), p.position().add(0, 1.2, 0), 30, 0.4, 0.8);
        say(p, grow ? "I am Groot." : "You are yourself again");
    }

    public static boolean use(ServerPlayer p, Ability ability) {
        if (!big(p)) return false;
        return switch (ability) {
            case VINE -> vine(p);
            case BARKDOME -> dome(p);
            case FIREFLIES -> fireflies(p);
            case ROOTS -> roots(p);
            default -> false;
        };
    }

    /** People, pets and villagers: never hurt by his roots or lash by accident. */
    private static boolean friend(ServerPlayer p, Entity e) {
        return e == p || e.isAlliedTo(p) || e instanceof AbstractVillager || e instanceof IronGolem
                || e instanceof OwnableEntity pet && pet.getOwnerUUID() != null;
    }

    private static boolean target(ServerPlayer p, Entity e) {
        return e instanceof LivingEntity living && living.isAlive() && !e.isSpectator()
                && !(e instanceof ArmorStand) && !friend(p, e);
    }

    /** His arm shoots out and runs through everything in a line, dragging it closer. */
    private static boolean vine(ServerPlayer p) {
        Vec3 start = p.getEyePosition(), look = p.getLookAngle();
        Vec3 end = start.add(look.scale(16));
        HitResult wall = p.pick(16, 1f, false);
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        anim(p, ANIM_VINE, 14);
        fx(p, FX_VINE, end, 14);
        sound(p, SoundEvents.FISHING_BOBBER_THROW, 1.2f, 0.6f);
        sound(p, SoundEvents.WOOD_BREAK, 1f, 0.7f);
        for (Entity e : p.level().getEntities(p, new AABB(start, end).inflate(1.5))) {
            if (!target(p, e) || e.getBoundingBox().inflate(0.6).clip(start, end).isEmpty()) continue;
            if (!e.hurt(p.damageSources().playerAttack(p), 9)) continue;
            if (!(e instanceof WitherBoss) && !(e instanceof EnderDragon)) {
                Vec3 pull = p.position().subtract(e.position()).multiply(1, 0, 1);
                double far = pull.length();
                if (far > 2) {
                    e.setDeltaMovement(pull.normalize().scale(Math.min(1.4, far * 0.14)).add(0, 0.35, 0));
                    e.hurtMarked = true;
                }
            }
            bits(p.serverLevel(), e.position().add(0, e.getBbHeight() / 2, 0), 10, 0.3, 0.3);
        }
        return true;
    }

    /** "We are Groot": a ball of branches that keeps everyone inside it safe. */
    private static boolean dome(ServerPlayer p) {
        DOMES.removeIf(d -> d.owner.equals(p.getUUID()));
        DOMES.add(new Dome(p.getUUID(), p.serverLevel(), p.position(), p.server.getTickCount() + DOME_TICKS));
        anim(p, ANIM_BARK, 30);
        fx(p, FX_BARK, p.position(), DOME_TICKS);
        sound(p, SoundEvents.AZALEA_LEAVES_PLACE, 1.6f, 0.5f);
        sound(p, SoundEvents.WOOD_PLACE, 1.4f, 0.5f);
        return true;
    }

    /** Glowing motes that light up the dark, show what is hiding and soothe friends. */
    private static boolean fireflies(ServerPlayer p) {
        anim(p, ANIM_FLIES, 30);
        fx(p, FX_FLIES, p.position(), 240);
        sound(p, SoundEvents.AMETHYST_BLOCK_CHIME, 1.5f, 1.2f);
        sound(p, SoundEvents.BEACON_ACTIVATE, 0.5f, 1.8f);
        for (Entity e : p.level().getEntities((Entity) null, p.getBoundingBox().inflate(24))) {
            if (!(e instanceof LivingEntity living) || !living.isAlive() || living instanceof ArmorStand) continue;
            if (friend(p, e) || e instanceof Player) {
                if (e instanceof Player) living.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 500, 0, true, false));
                living.heal(6);
            } else {
                living.addEffect(new MobEffectInstance(MobEffects.GLOWING, 240, 0, false, false));
            }
        }
        return true;
    }

    /** Roots burst from the ground and hold everything nearby. */
    private static boolean roots(ServerPlayer p) {
        List<Entity> near = p.level().getEntities(p, p.getBoundingBox().inflate(8, 3, 8),
                e -> target(p, e) && !(e instanceof WitherBoss) && !(e instanceof EnderDragon)
                        && !(e instanceof Player other && other.isCreative())
                        && e.distanceTo(p) <= 8);
        if (near.isEmpty()) {
            say(p, "Nothing close enough to grab");
            return false;
        }
        anim(p, ANIM_ROOT, 24);
        sound(p, SoundEvents.ROOTED_DIRT_BREAK, 2f, 0.5f);
        sound(p, SoundEvents.WOOD_BREAK, 1.4f, 0.5f);
        for (Entity e : near) {
            LivingEntity living = (LivingEntity) e;
            ROOTS.removeIf(r -> r.target == living);
            ROOTS.add(new Root(p.getUUID(), living, living.position(), p.server.getTickCount() + ROOT_TICKS));
            living.hurt(p.damageSources().playerAttack(p), 4);
            Network.around(living, new Network.Vine(p.getId(), FX_ROOT, living.position(),
                    ROOT_TICKS, living.getBbWidth()));
        }
        return true;
    }

    /** Held fast by roots: cannot strike anyone. */
    static boolean rooted(Entity e) {
        for (Root r : ROOTS) if (r.target == e) return true;
        return false;
    }

    /** Whether the branches take this hit: it comes from outside a ball that the victim is inside. */
    static boolean shields(LivingEntity victim, Vec3 from) {
        if (from == null) return false;
        for (Dome d : DOMES) {
            if (d.level == victim.level() && inside(d, victim.position().add(0, 0.5, 0)) && !inside(d, from)) return true;
        }
        return false;
    }

    private static boolean inside(Dome d, Vec3 at) {
        return at.distanceTo(d.at.add(0, 1, 0)) < DOME;
    }

    static void tick(MinecraftServer server) {
        long now = server.getTickCount();
        for (Iterator<Dome> it = DOMES.iterator(); it.hasNext(); ) {
            Dome d = it.next();
            if (now >= d.until) {
                it.remove();
                bits(d.level, d.at.add(0, 1.5, 0), 80, 1.8, 1.2);
                d.level.playSound(null, d.at.x, d.at.y, d.at.z, SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.PLAYERS, 1.5f, 0.6f);
                continue;
            }
            Vec3 middle = d.at.add(0, 1, 0);
            for (Entity e : d.level.getEntities((Entity) null, new AABB(middle, middle).inflate(DOME + 3))) {
                Vec3 at = e.position().add(0, e.getBbHeight() / 2, 0);
                if (e instanceof Projectile shot) { // bounces off the outside
                    Vec3 v = shot.getDeltaMovement();
                    if (!inside(d, at) && inside(d, at.add(v)) && v.lengthSqr() > 0.01) {
                        shot.setDeltaMovement(v.scale(-0.25));
                        shot.hurtMarked = true;
                        d.level.playSound(null, e.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 1f, 1.2f);
                    }
                } else if (e instanceof net.minecraft.world.entity.monster.Enemy && at.distanceTo(middle) < DOME + 0.4) {
                    Vec3 out = at.subtract(middle).multiply(1, 0, 1);
                    if (out.lengthSqr() < 0.01) out = new Vec3(1, 0, 0);
                    e.setDeltaMovement(out.normalize().scale(0.35).add(0, 0.1, 0)); // pushed out
                    e.hurtMarked = true;
                }
            }
        }
        for (Iterator<Root> it = ROOTS.iterator(); it.hasNext(); ) {
            Root r = it.next();
            if (now >= r.until || !r.target.isAlive() || r.target.isRemoved()) {
                it.remove();
                continue;
            }
            if (r.target instanceof ServerPlayer held) {
                if (held.position().distanceToSqr(r.at) > 0.09) held.teleportTo(r.at.x, r.at.y, r.at.z);
            } else {
                r.target.setPos(r.at.x, r.at.y, r.at.z);
                r.target.setDeltaMovement(Vec3.ZERO);
            }
        }
        for (ServerPlayer p : server.getPlayerList().getPlayers()) { // he slowly regrows
            if (p.tickCount % 50 == 0 && big(p) && p.isAlive() && p.getHealth() < p.getMaxHealth()) p.heal(1);
        }
    }

    private static void anim(ServerPlayer p, int type, int ticks) {
        Network.around(p, new Network.Anim(p.getId(), type, ticks));
    }

    private static void fx(ServerPlayer p, int kind, Vec3 at, int ticks) {
        Network.around(p, new Network.Vine(p.getId(), kind, at, ticks, 0));
    }

    private static void bits(ServerLevel level, Vec3 at, int count, double wide, double high) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_LOG.defaultBlockState()),
                at.x, at.y, at.z, count, wide, high, wide, 0.05);
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.level().playSound(null, p.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    private static void say(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), true);
    }
}
