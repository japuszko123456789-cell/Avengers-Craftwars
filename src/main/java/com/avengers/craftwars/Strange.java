package com.avengers.craftwars;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/** Doctor Strange on the server: time stone, shield, crimson bands and the sling ring portal. */
public final class Strange {
    public static final int ANIM_BANDS = 13, ANIM_SHIELD = 14, ANIM_PORTAL = 15, ANIM_TIME = 16;
    public static final int SHIELD_TICKS = 100, PORTAL_TICKS = 200, FAIL_COOLDOWN = 200;
    public static final int TIME_TICKS = 120, BAND_TICKS = 160, BOSS_BAND_TICKS = 60, GAME_TICKS = 400;
    public static final double TIME_RADIUS = 12, PORTAL_RADIUS = 1.35;

    private static final Map<UUID, Integer> SHIELDS = new HashMap<>();
    private static final Map<UUID, Stop> STOPS = new HashMap<>();
    private static final Map<UUID, Band> BANDS = new HashMap<>();
    private static final Map<UUID, Portal> OPENING = new HashMap<>(); // the minigame is being played
    private static final Map<UUID, Portal> PORTALS = new HashMap<>();
    private static final Set<Integer> FROZEN = new HashSet<>(), BOUND = new HashSet<>();

    /** A bubble of stopped time. */
    private static final class Stop {
        ServerLevel level;
        Vec3 at;
        int age;
        final Set<LivingEntity> held = new HashSet<>();
        final Map<Projectile, Object[]> shots = new HashMap<>(); // speed and gravity to give back
    }

    private static final class Band {
        LivingEntity target;
        Vec3 spot;
        int age, length;
    }

    private static final class Portal {
        UUID owner;
        ServerLevel level;
        Vec3 at, to;
        Direction facing;
        int age;
    }

    static void reset() {
        SHIELDS.clear();
        STOPS.clear();
        BANDS.clear();
        OPENING.clear();
        PORTALS.clear();
        FROZEN.clear();
        BOUND.clear();
    }

    /** Ends everything this player has going, for death, logout or a change of power. */
    static void stop(ServerPlayer p) {
        UUID id = p.getUUID();
        SHIELDS.remove(id);
        Stop stop = STOPS.remove(id);
        if (stop != null) resume(p.getId(), stop);
        Band band = BANDS.remove(id);
        if (band != null) unbind(p.getId(), band);
        Portal portal = OPENING.remove(id);
        if (portal != null) close(portal);
        portal = PORTALS.remove(id);
        if (portal != null) close(portal);
    }

    public static boolean frozen(Entity e) {
        return FROZEN.contains(e.getId());
    }

    /** Held by his magic: it cannot attack. */
    static boolean helpless(Entity e) {
        return FROZEN.contains(e.getId()) || BOUND.contains(e.getId());
    }

    static boolean use(ServerPlayer p, Ability ability) {
        return switch (ability) {
            case TIME -> time(p);
            case SHIELD -> shield(p);
            case BANDS -> bands(p);
            case PORTAL -> startGame(p);
            default -> false;
        };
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

    // ---- time stone ----

    private static boolean time(ServerPlayer p) {
        if (STOPS.containsKey(p.getUUID())) return false;
        Stop stop = new Stop();
        stop.level = p.serverLevel();
        stop.at = p.position();
        STOPS.put(p.getUUID(), stop);
        catchNew(p, stop);
        Network.around(p, new Network.Anim(p.getId(), ANIM_TIME, 30));
        sound(p, SoundEvents.BEACON_POWER_SELECT, 1f, 0.6f);
        sound(p, SoundEvents.BELL_RESONATE, 0.6f, 1.6f);
        return true;
    }

    /** Players and the very biggest bosses are not stopped. */
    private static boolean huge(LivingEntity e) {
        return e instanceof EnderDragon || e instanceof WitherBoss || e.getBbWidth() > 3f;
    }

    private static void catchNew(ServerPlayer p, Stop stop) {
        AABB box = AABB.ofSize(stop.at, TIME_RADIUS * 2, TIME_RADIUS * 2, TIME_RADIUS * 2);
        boolean changed = stop.age == 0;
        for (LivingEntity e : stop.level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e instanceof Player || e instanceof ArmorStand || huge(e) || !e.isAlive()
                    || e.position().distanceTo(stop.at) > TIME_RADIUS) continue;
            if (stop.held.add(e)) {
                FROZEN.add(e.getId());
                changed = true;
            }
        }
        for (Projectile shot : stop.level.getEntitiesOfClass(Projectile.class, box)) {
            if (stop.shots.containsKey(shot) || shot.position().distanceTo(stop.at) > TIME_RADIUS
                    || shot.getDeltaMovement().lengthSqr() < 0.01) continue;
            stop.shots.put(shot, new Object[]{shot.getDeltaMovement(), shot.isNoGravity()});
        }
        if (changed) tellStop(p.getId(), stop, TIME_TICKS - stop.age);
    }

    private static void tellStop(int caster, Stop stop, int ticks) {
        Network.in(stop.level, new Network.Frozen(caster, stop.at,
                stop.held.stream().mapToInt(Entity::getId).toArray(), Math.max(0, ticks)));
    }

    private static void holdStill(Stop stop) {
        for (LivingEntity e : stop.held) {
            // their own tick is skipped, so count these down here or they could only be hit once
            if (e.invulnerableTime > 0) e.invulnerableTime--;
            if (e.hurtTime > 0) e.hurtTime--;
            if (e instanceof Creeper creeper) creeper.setSwellDir(-1);
        }
        for (var entry : stop.shots.entrySet()) {
            Projectile shot = entry.getKey();
            shot.setDeltaMovement(Vec3.ZERO);
            shot.setNoGravity(true);
            shot.hurtMarked = true;
        }
    }

    private static void resume(int caster, Stop stop) {
        for (LivingEntity e : stop.held) {
            FROZEN.remove(e.getId());
            e.hurtMarked = true; // whatever hits it took send it flying now
        }
        for (var entry : stop.shots.entrySet()) {
            Projectile shot = entry.getKey();
            shot.setDeltaMovement((Vec3) entry.getValue()[0]);
            shot.setNoGravity((Boolean) entry.getValue()[1]);
            shot.hurtMarked = true;
        }
        Network.in(stop.level, new Network.Frozen(caster, stop.at, new int[0], 0));
        stop.level.playSound(null, BlockPos.containing(stop.at), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS,
                0.8f, 1.4f);
    }

    // ---- crimson bands ----

    private static boolean bands(ServerPlayer p) {
        LivingEntity target = Abilities.aim(p, 20);
        if (target == null) {
            say(p, "Aim at a target");
            return false;
        }
        Band old = BANDS.remove(p.getUUID());
        if (old != null) unbind(p.getId(), old);
        Band band = new Band();
        band.target = target;
        band.spot = target.position().add(0, target.onGround() && !huge(target) ? 0.35 : 0, 0);
        band.length = huge(target) || target.getBbWidth() > 2.5f ? BOSS_BAND_TICKS : BAND_TICKS;
        target.hurt(p.damageSources().playerAttack(p), 4f);
        BANDS.put(p.getUUID(), band);
        BOUND.add(target.getId());
        Network.in(p.serverLevel(), new Network.Bands(p.getId(), target.getId(), band.length));
        Network.around(p, new Network.Anim(p.getId(), ANIM_BANDS, 24));
        sound(p, SoundEvents.TRIDENT_RIPTIDE_1, 0.5f, 1.3f);
        sound(p, SoundEvents.CHAIN_PLACE, 1f, 0.6f);
        return true;
    }

    private static boolean holdBound(ServerPlayer p, Band band) {
        LivingEntity t = band.target;
        if (!p.isAlive() || !t.isAlive() || t.level() != p.level() || t.distanceTo(p) > 48) return false;
        if (!huge(t)) {
            Vec3 pull = band.spot.subtract(t.position()).scale(0.3);
            t.setDeltaMovement(pull);
            t.hurtMarked = true;
            t.fallDistance = 0;
            if (t instanceof Mob mob) mob.getNavigation().stop();
        }
        t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 10, 6, false, false));
        if (++band.age < band.length) return true;
        t.invulnerableTime = 0;
        t.hurt(p.damageSources().playerAttack(p), 2f);
        return false;
    }

    private static void unbind(int caster, Band band) {
        BOUND.remove(band.target.getId());
        if (band.target.level() instanceof ServerLevel level) {
            Network.in(level, new Network.Bands(caster, band.target.getId(), 0));
        }
    }

    // ---- sling ring ----

    private static boolean startGame(ServerPlayer p) {
        UUID id = p.getUUID();
        if (OPENING.containsKey(id) || PORTALS.containsKey(id)) return false;
        // where it leads is settled now, so you can see it while it opens
        Vec3 to = destination(p.serverLevel(), p.position(), p);
        if (to == null) {
            say(p, "No safe place found, try again");
            Abilities.cooldown(p, Ability.PORTAL, 20);
            return false;
        }
        Portal portal = new Portal();
        portal.owner = id;
        portal.level = p.serverLevel();
        portal.facing = p.getDirection(); // square to the world, so the view lines up with where you arrive
        Vec3 ahead = Vec3.atLowerCornerOf(portal.facing.getNormal());
        portal.at = p.position().add(ahead.scale(2.5)).add(0, 1.2, 0);
        portal.to = to;
        OPENING.put(id, portal);
        tellPortal(portal, 0, GAME_TICKS);
        sendView(portal);

        // keys that no ability or basic Minecraft action uses, so a late press does nothing
        List<Character> pool = new ArrayList<>();
        for (char c : "JUIOYXB".toCharArray()) pool.add(c);
        Collections.shuffle(pool);
        StringBuilder keys = new StringBuilder();
        for (int i = 0; i < 4; i++) keys.append(pool.get(i));
        Network.to(p, new Network.PortalGame(keys.toString()));
        Network.around(p, new Network.Anim(p.getId(), ANIM_PORTAL, GAME_TICKS));
        sound(p, SoundEvents.FIRECHARGE_USE, 0.5f, 1.7f);
        return false; // the cooldown starts when the minigame ends
    }

    /** One key hit: the portal opens a little more. */
    static void progress(ServerPlayer p, int hits) {
        Portal portal = OPENING.get(p.getUUID());
        if (portal == null || hits < 1 || hits > 3) return;
        tellPortal(portal, hits, GAME_TICKS - portal.age);
        portal.level.playSound(null, BlockPos.containing(portal.at), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS,
                0.5f, 1f + hits * 0.2f);
    }

    static void result(ServerPlayer p, boolean won) {
        Portal portal = OPENING.remove(p.getUUID());
        if (portal == null) return;
        if (!won || !p.isAlive() || !Power.isStrange(p) || p.serverLevel() != portal.level) {
            close(portal);
            say(p, "The portal fizzles out");
            sound(p, SoundEvents.FIRE_EXTINGUISH, 0.6f, 1.4f);
            Network.around(p, new Network.Anim(p.getId(), ANIM_PORTAL, 0));
            Abilities.cooldown(p, Ability.PORTAL, FAIL_COOLDOWN);
            return;
        }
        portal.age = 0;
        PORTALS.put(p.getUUID(), portal);
        tellPortal(portal, 4, PORTAL_TICKS);
        Network.around(p, new Network.Anim(p.getId(), ANIM_PORTAL, 30));
        sound(p, SoundEvents.PORTAL_TRIGGER, 0.35f, 1.6f);
        say(p, "Portal open: walk through it");
        Abilities.cooldown(p, Ability.PORTAL, Ability.PORTAL.cooldown);
    }

    private static void tellPortal(Portal portal, int stage, int ticks) {
        Network.in(portal.level, new Network.PortalShape(portal.owner, portal.at, portal.facing.get2DDataValue(),
                stage, Math.max(0, ticks)));
    }

    private static void close(Portal portal) {
        tellPortal(portal, 0, 0);
    }

    /** The blocks you can see through the portal: those with a face open to the air, ahead of where you land. */
    private static void sendView(Portal portal) {
        ServerLevel level = portal.level;
        BlockPos base = BlockPos.containing(portal.to);
        Direction f = portal.facing, side = f.getClockWise();
        List<int[]> found = new ArrayList<>();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(), next = new BlockPos.MutableBlockPos();
        for (int far = 0; far < 26; far++) {
            int wide = Math.min(20, 5 + far);
            for (int across = -wide; across <= wide; across++) {
                for (int up = -7; up <= 13; up++) {
                    int dx = f.getStepX() * far + side.getStepX() * across, dz = f.getStepZ() * far + side.getStepZ() * across;
                    at.set(base.getX() + dx, base.getY() + up, base.getZ() + dz);
                    BlockState state = level.getBlockState(at);
                    if (state.isAir()) continue;
                    boolean open = false;
                    for (Direction d : Direction.values()) {
                        next.setWithOffset(at, d);
                        if (!level.getBlockState(next).canOcclude()) {
                            open = true;
                            break;
                        }
                    }
                    if (open) found.add(new int[]{(dx + 32) << 12 | (up + 32) << 6 | (dz + 32), Block.getId(state)});
                }
            }
        }
        int n = Math.min(found.size(), 6000);
        int[] where = new int[n], states = new int[n];
        for (int i = 0; i < n; i++) {
            where[i] = found.get(i)[0];
            states[i] = found.get(i)[1];
        }
        Network.in(level, new Network.PortalScene(portal.owner, where, states));
    }

    /** A dry spot to stand on, 1000 to 1500 blocks away in a random direction. */
    private static Vec3 destination(ServerLevel level, Vec3 from, ServerPlayer p) {
        if (true) return new Vec3(1200.5, -60, 0.5);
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
            Integer shield = SHIELDS.get(id);
            if (shield != null) {
                if (shield <= 0) SHIELDS.remove(id);
                else SHIELDS.put(id, shield - 1);
            }
            Stop stop = STOPS.get(id);
            if (stop != null) {
                if (++stop.age >= TIME_TICKS || p.serverLevel() != stop.level) {
                    STOPS.remove(id);
                    resume(p.getId(), stop);
                } else {
                    if (stop.age % 2 == 0) catchNew(p, stop);
                    holdStill(stop);
                }
            }
            Band band = BANDS.get(id);
            if (band != null && !holdBound(p, band)) {
                BANDS.remove(id);
                unbind(p.getId(), band);
            }
        }
        for (Iterator<Portal> it = OPENING.values().iterator(); it.hasNext(); ) {
            Portal portal = it.next();
            if (portal.age++ > GAME_TICKS) { // the minigame never answered
                it.remove();
                close(portal);
            }
        }
        for (Iterator<Portal> it = PORTALS.values().iterator(); it.hasNext(); ) {
            Portal portal = it.next();
            if (portal.age++ > PORTAL_TICKS) {
                it.remove();
                close(portal);
                continue;
            }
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

    private static void say(ServerPlayer p, String text) {
        p.displayClientMessage(Component.literal(text), true);
    }

    private static void sound(ServerPlayer p, SoundEvent sound, float volume, float pitch) {
        p.serverLevel().playSound(null, p.blockPosition(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
