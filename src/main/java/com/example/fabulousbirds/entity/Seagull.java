package com.example.fabulousbirds.entity;

import com.example.fabulousbirds.BirdProfile;
import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.ai.BirdGoals;
import com.example.fabulousbirds.registry.ModSounds;
import com.example.fabulousbirds.world.RoutineClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A seagull of beaches and stony shores. It glides and circles over the shore, walks and pecks on the beach, floats on
 * the water and takes off from it, plunge-dives for cod and salmon, snatches food from players and, offered a fish,
 * shows where a buried treasure chest lies. Gulls come by day in groups of up to three and are gone at night.
 */
public class Seagull extends WildBird {
	/** Pecking at the ground: the client animates the quick pecks itself. */
	private static final EntityDataAccessor<Boolean> DATA_PECKING = SynchedEntityData.defineId(Seagull.class, EntityDataSerializers.BOOLEAN);
	/** Beak open: calling, gulping something down. */
	private static final EntityDataAccessor<Boolean> DATA_GAPING = SynchedEntityData.defineId(Seagull.class, EntityDataSerializers.BOOLEAN);

	/** At night a gull goes as soon as no player is this close. */
	private static final double NIGHT_KEEP_DISTANCE = 32.0;
	/** Gulls stay within this many blocks of their home shore. */
	public static final double HOME_RANGE = 48.0;

	/** The bit of shore the gull belongs to (where it spawned). Saved. */
	private @Nullable BlockPos home;
	/** No fishing before this tick (just ate). Saved. */
	public long mealCooldownUntil;
	/** No food stealing before this tick. Saved. */
	public long stealCooldownUntil;
	/** Next tick the fishing goal considers a hunt. */
	public long nextFishingCheck;
	/** Ticks with something in the beak: a gull that got interrupted eats its catch once it is down somewhere. */
	private int heldTicks;
	private int gapeTicks;
	/** No new wingbeat sound before this tick: each flap file already holds several beats (1.3–1.6 s). */
	private int nextFlapTick;

	/** Client-side eased pecking weight: 0 upright .. 1 pecking. */
	public float peck;
	public float oPeck;
	/** Client-side eased beak opening: 0 closed .. 1 open. */
	public float gape;
	public float oGape;

	public Seagull(final EntityType<? extends Seagull> type, final Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, 6.0)
			.add(Attributes.FLYING_SPEED, 0.4)
			.add(Attributes.MOVEMENT_SPEED, 0.26) // a brisk walk across the beach (songbirds: 0.2)
			.add(Attributes.FOLLOW_RANGE, 24.0);
	}

	/** On sand, gravel or shore rock under the open sky; natural spawns only by day. */
	public static boolean checkSeagullSpawnRules(final EntityType<Seagull> type, final LevelAccessor level, final EntitySpawnReason reason,
		final BlockPos pos, final RandomSource random) {
		if (!level.getBlockState(pos.below()).is(BirdProfile.SHORE) || level.getRawBrightness(pos, 0) <= 8 || !level.canSeeSky(pos)) {
			return false;
		}
		boolean natural = reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION;
		return !natural || level instanceof ServerLevelAccessor server && server.getLevel().isBrightOutside();
	}

	// ------------------------------------------------------------------------------------------------ FabulousBird

	@Override
	public BirdProfile fabulousbirds$profile() {
		return BirdProfile.SEAGULL;
	}

	// ------------------------------------------------------------------------------------------------ setup

	@Override
	protected void registerGoals() {
		BirdGoals.registerSeagull(this, this.goalSelector);
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_PECKING, false);
		entityData.define(DATA_GAPING, false);
	}

	public boolean isPecking() {
		return this.entityData.get(DATA_PECKING);
	}

	@Override
	public void setPecking(final boolean pecking) {
		if (this.entityData.get(DATA_PECKING) != pecking) {
			this.entityData.set(DATA_PECKING, pecking);
		}
	}

	/** Open the beak for a few ticks, while calling. Server only: the client follows the synced flag. */
	public void gape(final int ticks) {
		if (this.level().isClientSide()) {
			// Vanilla also runs playAmbientSound on the client; opening the beak there would never close it again
			// (only the server counts gapeTicks down).
			return;
		}
		this.gapeTicks = Math.max(this.gapeTicks, ticks);
		if (!this.entityData.get(DATA_GAPING)) {
			this.entityData.set(DATA_GAPING, true);
		}
	}

	public BlockPos home() {
		if (this.home == null) {
			this.home = this.blockPosition();
		}
		return this.home;
	}

	public void setHome(final BlockPos home) {
		this.home = home.immutable();
	}

	public Vec3 homeCentre() {
		return Vec3.atBottomCenterOf(this.home());
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.store("Home", BlockPos.CODEC, this.home());
		output.putLong("MealCooldown", this.mealCooldownUntil);
		output.putLong("StealCooldown", this.stealCooldownUntil);
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.home = input.read("Home", BlockPos.CODEC).orElse(null);
		this.mealCooldownUntil = input.getLongOr("MealCooldown", 0L);
		this.stealCooldownUntil = input.getLongOr("StealCooldown", 0L);
	}

	@Override
	public int getMaxSpawnClusterSize() {
		return FabulousBirdsConfig.get().seagulls.groupSizeMax; // largest group per natural spawn (vanilla: 4)
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(final ServerLevelAccessor level, final DifficultyInstance difficulty, final EntitySpawnReason reason,
		@Nullable final SpawnGroupData groupData) {
		this.home = this.blockPosition();
		return super.finalizeSpawn(level, difficulty, reason, groupData);
	}

	/**
	 * By day a gull stays while a player is within 64 blocks, like every {@link WildBird}. At night it is gone as soon
	 * as no player is within 32 blocks (unless it is persistent, a named gull: that one roosts).
	 */
	@Override
	public void checkDespawn() {
		if (!this.isPersistenceRequired() && !this.requiresCustomPersistence() && this.isNight()) {
			Player near = this.level().getNearestPlayer(this.getX(), this.getY(), this.getZ(), NIGHT_KEEP_DISTANCE,
				e -> e instanceof Player p && !p.isSpectator());
			if (near == null) {
				this.discard();
				return;
			}
		}
		super.checkDespawn();
	}

	private boolean isNight() {
		RoutineClock.Phase override = this.fabulousbirds$brain().phaseOverride;
		return override != null ? override == RoutineClock.Phase.NIGHT : RoutineClock.isNight(this.level());
	}

	// ------------------------------------------------------------------------------------------------ the beak

	/** What the gull holds in its beak (empty if nothing). */
	public ItemStack heldItem() {
		return this.getItemBySlot(EquipmentSlot.MAINHAND);
	}

	public boolean holdsSomething() {
		return !this.heldItem().isEmpty();
	}

	/** Take one item in the beak; it falls out if the gull dies. */
	public void hold(final ItemStack stack) {
		this.setItemSlotAndDropWhenKilled(EquipmentSlot.MAINHAND, stack.copyWithCount(1));
	}

	/** Let go of whatever is in the beak: it falls to the ground (no one's offering). */
	public void dropHeldItem() {
		ItemStack held = this.heldItem();
		if (held.isEmpty() || !(this.level() instanceof ServerLevel level)) {
			return;
		}
		this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		ItemEntity item = new ItemEntity(level, this.getX(), this.getY() + 0.3, this.getZ(), held);
		item.setPickUpDelay(20);
		level.addFreshEntity(item);
	}

	/** Swallow what is in the beak: crumbs, a gulp, and no hunting for a while. */
	public void eatHeldItem() {
		ItemStack held = this.heldItem();
		if (held.isEmpty()) {
			return;
		}
		this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		if (this.level() instanceof ServerLevel level) {
			Vec3 beak = this.position().add(this.getLookAngle().scale(0.35)).add(0, 0.45, 0);
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, held.getItem()), beak.x, beak.y, beak.z, 6, 0.08, 0.05, 0.08, 0.05);
			int cooldown = FabulousBirdsConfig.get().seagulls.mealCooldown;
			this.mealCooldownUntil = level.getGameTime() + cooldown + this.random.nextInt(Math.max(1, cooldown * 7 / 10));
		}
		this.playSound(SoundEvents.GENERIC_EAT.value(), 0.5F, 1.2F + this.random.nextFloat() * 0.2F);
	}

	// ------------------------------------------------------------------------------------------------ ticking

	/** Gulls float on the water but never settle into the resting pose (feet tucked in) there. */
	@Override
	public void fabulousbirds$setResting(final boolean resting) {
		super.fabulousbirds$setResting(resting && !this.isInWater());
	}

	@Override
	protected void animationTick() {
		if (!this.level().isClientSide()) {
			if (this.fabulousbirds$resting() && this.isInWater()) {
				this.fabulousbirds$setResting(false); // drifted or was pushed into the water while resting
			}
			if (this.gapeTicks > 0 && --this.gapeTicks == 0) {
				this.entityData.set(DATA_GAPING, false);
			}
			this.heldTicks = this.holdsSomething() ? this.heldTicks + 1 : 0;
			var flight = this.fabulousbirds$flight();
			if (this.heldTicks > 300 && flight != null && flight.landed() && this.isAlive()) {
				this.eatHeldItem(); // carried it long enough: swallow it now it is down
			}
		}
		this.oPeck = this.peck;
		this.peck += ((this.entityData.get(DATA_PECKING) && this.onGround() ? 1.0F : 0.0F) - this.peck) * 0.35F;
		this.oGape = this.gape;
		this.gape += ((this.entityData.get(DATA_GAPING) ? 1.0F : 0.0F) - this.gape) * 0.4F;
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && this.isAlive()) {
			this.dropHeldItem(); // a gull that is hit lets go of its catch
		}
		return hurt;
	}

	// ------------------------------------------------------------------------------------------------ sounds

	@Override
	public @Nullable SoundEvent getAmbientSound() {
		if (Birds.quietNow(this)) {
			return null;
		}
		if (this.fabulousbirds$resting()) {
			return this.random.nextInt(5) == 0 ? ModSounds.SEAGULL_CALL : null;
		}
		// Awake: mostly calls, and every third time or so the long laughing call.
		return this.random.nextInt(3) == 0 ? ModSounds.SEAGULL_LAUGH : ModSounds.SEAGULL_CALL;
	}

	@Override
	public void playAmbientSound() {
		SoundEvent sound = this.getAmbientSound();
		if (sound != null) {
			this.playSound(sound);
			// The beak opens with the call (calls are about 1–1.7 s long, laughs 2.2–2.6 s).
			this.gape(sound == ModSounds.SEAGULL_LAUGH ? 44 : 24);
		}
	}

	/** Play a call now (with the beak opening), e.g. while pecking above a treasure. */
	public void call(final float volume) {
		this.playSound(ModSounds.SEAGULL_CALL, volume, this.getVoicePitch());
		this.gape(24);
	}

	/**
	 * The laughing call, e.g. as it makes off with a player's food. With something in its beak the gull keeps the beak
	 * shut (it doesn't drop its loot).
	 */
	public void laugh() {
		this.playSound(ModSounds.SEAGULL_LAUGH, this.getSoundVolume(), this.getVoicePitch());
		if (!this.holdsSomething()) {
			this.gape(44);
		}
	}

	/**
	 * The trill when a gull goes for something: a player's food, a fish it spotted in the water, or a fish a player
	 * threw for it.
	 */
	public void trill() {
		this.playSound(ModSounds.SEAGULL_TRILL, this.getSoundVolume(), this.getVoicePitch());
		this.gape(28);
	}

	@Override
	public int getAmbientSoundInterval() {
		return 240;
	}

	@Override
	public void playAlarm() {
		if (!this.isSilent() && !Birds.quietNow(this)) {
			this.call(this.getSoundVolume());
		}
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return ModSounds.SEAGULL_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return ModSounds.SEAGULL_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 0.9F;
	}

	/** Wingbeats only once the last flap file has (about) played out, since each file is a run of several beats. */
	@Override
	protected boolean isFlapping() {
		return this.tickCount >= this.nextFlapTick && super.isFlapping();
	}

	@Override
	protected void playFlapSound() {
		this.playSound(ModSounds.SEAGULL_FLAP, 0.18F, 0.95F + this.random.nextFloat() * 0.1F);
		this.nextFlapTick = this.tickCount + 28 + this.random.nextInt(9); // 1.4–1.8 s
	}
}
