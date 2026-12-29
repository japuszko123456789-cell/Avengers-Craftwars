package com.avengers.craftwars.roster;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.*;

/** A character in the world: a boss with a bar and phases, or somebody's minion. */
public class RosterEntity extends Monster {
    private static final EntityDataAccessor<String> CHARACTER =
            SynchedEntityData.defineId(RosterEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> ANIM =
            SynchedEntityData.defineId(RosterEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> ANIM_COUNT =
            SynchedEntityData.defineId(RosterEntity.class, EntityDataSerializers.INT);
    public static final int DEATH_TICKS = 40;

    private Difficulty difficulty = Difficulty.SQUAD;
    private UUID owner;
    private boolean fromPlayer;
    private int phase = 1, thinking = 40, life;
    private final Map<String, Integer> ready = new HashMap<>();
    private ServerBossEvent bar;

    // client side animation clock
    public String clientAnim = "";
    public int clientAnimStart, clientAnimCount;

    public RosterEntity(EntityType<? extends RosterEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.FOLLOW_RANGE, 48).add(Attributes.ARMOR, 0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(CHARACTER, "");
        entityData.define(ANIM, "");
        entityData.define(ANIM_COUNT, 0);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 16));
        targetSelector.addGoal(1, new HurtByTargetGoal(this) {
            @Override
            public boolean canUse() {
                LivingEntity by = getLastHurtByMob();
                return by != null && !Casting.friendly(RosterEntity.this, by) && super.canUse();
            }
        });
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false,
                e -> hostileSide() ? e instanceof Player
                        : e instanceof Monster && !Casting.friendly(this, e)));
    }

    public ResourceLocation characterId() { return ResourceLocation.tryParse(entityData.get(CHARACTER)); }
    public CharacterDef def() {
        return level().isClientSide() ? Roster.client(characterId()) : Roster.get(characterId());
    }
    public UUID owner() { return owner; }
    public Difficulty difficulty() { return difficulty; }
    /** Bosses and their minions fight players; a player's minions fight for the player. */
    boolean hostileSide() { return !fromPlayer; }
    private boolean isBoss() { return owner == null; }

    public String anim() { return entityData.get(ANIM); }
    public int animCount() { return entityData.get(ANIM_COUNT); }

    void play(String anim) {
        entityData.set(ANIM, anim);
        entityData.set(ANIM_COUNT, entityData.get(ANIM_COUNT) + 1);
    }

    private void apply(CharacterDef def, float healthScale) {
        entityData.set(CHARACTER, def.id.toString());
        Objects.requireNonNull(getAttribute(Attributes.MAX_HEALTH)).setBaseValue(Math.min(1024, def.health * healthScale));
        Objects.requireNonNull(getAttribute(Attributes.MOVEMENT_SPEED)).setBaseValue(0.28 * def.speed);
        Objects.requireNonNull(getAttribute(Attributes.ARMOR)).setBaseValue(def.armor);
        setHealth(getMaxHealth());
        setCustomName(Component.literal(def.name));
        refreshDimensions();
        setPersistenceRequired();
    }

    public void setupBoss(CharacterDef def, Difficulty difficulty) {
        this.difficulty = difficulty;
        apply(def, difficulty.health);
        Objects.requireNonNull(getAttribute(Attributes.KNOCKBACK_RESISTANCE)).setBaseValue(0.9);
    }

    void setupMinion(CharacterDef def, UUID owner, Difficulty difficulty) {
        this.owner = owner;
        this.difficulty = difficulty;
        this.fromPlayer = ((net.minecraft.server.level.ServerLevel) level()).getPlayerByUUID(owner) != null;
        apply(def, 1);
        Objects.requireNonNull(getAttribute(Attributes.ATTACK_DAMAGE)).setBaseValue(4 * (fromPlayer ? 1 : difficulty.damage));
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        CharacterDef def = def();
        return def == null ? super.getDimensions(pose)
                : EntityDimensions.scalable(def.width * def.scale, def.height * def.scale);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (CHARACTER.equals(key)) refreshDimensions();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        CharacterDef def = def();
        if (def == null) return;
        if (!isBoss()) {
            var master = ((net.minecraft.server.level.ServerLevel) level()).getEntity(owner);
            if (++life > 20 * 90 || master == null || !master.isAlive()) discard();
            return;
        }
        float part = getHealth() / getMaxHealth();
        int now = Math.min(difficulty.phases, part > 0.66f ? 1 : part > 0.33f ? 2 : 3);
        if (now > phase) {
            phase = now;
            ready.clear();
            thinking = 30;
            play("phase");
            playSound(net.minecraft.sounds.SoundEvents.ENDER_DRAGON_GROWL, 2f, 1.2f);
        }
        if (bar != null) {
            bar.setProgress(part);
            RosterNet.bar(bar, this, phase);
        }
        if (Casting.busy(this)) {
            getNavigation().stop();
            if (getTarget() != null) getLookControl().setLookAt(getTarget(), 30, 30);
            return;
        }
        if (--thinking > 0 || getTarget() == null) return;
        thinking = 10;
        attack(def);
    }

    /** Picks a ready ability that can reach somebody, preferring ultimates once they unlock. */
    private void attack(CharacterDef def) {
        LivingEntity target = getTarget();
        List<LivingEntity> targets = new ArrayList<>();
        targets.add(target);
        List<Player> others = new ArrayList<>(level().players());
        Collections.shuffle(others);
        for (Player p : others) {
            if (targets.size() >= difficulty.targets) break;
            if (p != target && Casting.canHit(this, p) && distanceTo(p) < 40) targets.add(p);
        }
        double distance = distanceTo(target);
        List<CharacterDef.Skill> options = new ArrayList<>();
        for (CharacterDef.Skill s : def.skills) {
            if (s.minPhase > phase || s.type == AbilityType.FLIGHT || tickCount < ready.getOrDefault(s.id, 0)) continue;
            boolean reaches = switch (s.type) {
                case MELEE -> distance <= s.range;
                case AREA -> distance <= s.radius;
                case PROJECTILE, BEAM, ZONES, GRAB -> distance <= s.range;
                case DASH -> distance > 3 && distance <= s.range;
                case TELEPORT -> distance > 6;
                case BUFF -> getHealth() < getMaxHealth() * 0.6f;
                default -> true;
            };
            if (reaches) {
                options.add(s);
                if (s.ultimate) {
                    options.add(s);
                    options.add(s);
                }
            }
        }
        if (options.isEmpty()) return;
        CharacterDef.Skill s = options.get(random.nextInt(options.size()));
        ready.put(s.id, tickCount + Math.round(s.cooldown * difficulty.cooldown * (phase == 3 ? 0.8f : 1)));
        lookAt(target, 60, 60);
        RosterNet.casting(bar, s.name);
        Casting.start(this, s, targets, difficulty.damage, difficulty.windup, difficulty.health);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof LivingEntity by && by != this && Casting.friendly(this, by)) return false;
        return super.hurt(source, amount);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        CharacterDef def = def();
        if (!isBoss() || def == null) return;
        if (bar == null) bar = new ServerBossEvent(Component.literal(def.name), BossEvent.BossBarColor.PURPLE,
                BossEvent.BossBarOverlay.PROGRESS);
        bar.addPlayer(player);
        RosterNet.barFor(player, bar, this, phase);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        if (bar != null) bar.removePlayer(player);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide()) {
            Casting.stop(this);
            play("death");
            if (bar != null) bar.removeAllPlayers();
        }
    }

    @Override
    protected void tickDeath() {
        if (++deathTime >= DEATH_TICKS && !level().isClientSide() && !isRemoved()) remove(RemovalReason.KILLED);
    }

    @Override
    public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Character", entityData.get(CHARACTER));
        tag.putString("Difficulty", difficulty.name());
        tag.putBoolean("FromPlayer", fromPlayer);
        if (owner != null) tag.putUUID("Owner", owner);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(CHARACTER, tag.getString("Character"));
        for (Difficulty d : Difficulty.values()) if (d.name().equals(tag.getString("Difficulty"))) difficulty = d;
        fromPlayer = tag.getBoolean("FromPlayer");
        if (tag.hasUUID("Owner")) owner = tag.getUUID("Owner");
        refreshDimensions();
    }
}
