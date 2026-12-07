package com.example.fabulousbirds.entity;

import com.example.fabulousbirds.BirdProfile;
import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.ai.BirdGoals;
import com.example.fabulousbirds.registry.ModSounds;
import com.example.fabulousbirds.world.RoutineClock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A small ambient songbird. It flies with the same physics and goals as the parrots: flocks, perches, forages
 * on the ground, roosts at night and scatters when startled. It cannot be tamed and does not soar. Flocks of
 * 3–6 spawn in wooded biomes by day, and each flock shares one {@link SongbirdVariant}.
 */
public class Songbird extends WildBird {
	private static final EntityDataAccessor<Integer> DATA_VARIANT = SynchedEntityData.defineId(Songbird.class, EntityDataSerializers.INT);
	/** -1 leaning left, 0 upright, 1 leaning right: scanning the ground for food. */
	private static final EntityDataAccessor<Byte> DATA_LEAN = SynchedEntityData.defineId(Songbird.class, EntityDataSerializers.BYTE);
	/** Pecking at the ground: the client animates the quick pecks itself (smoother than syncing the head pitch). */
	private static final EntityDataAccessor<Boolean> DATA_PECKING = SynchedEntityData.defineId(Songbird.class, EntityDataSerializers.BOOLEAN);

	/** Sky flocks (horizontal distance): kept within this, removed beyond {@link #SKY_DESPAWN_DISTANCE}. */
	private static final double SKY_KEEP_DISTANCE = 96.0;
	private static final double SKY_DESPAWN_DISTANCE = 160.0;
	/** At night each sky-flock bird despawns with a 1 in this chance per tick, wherever the players are. */
	private static final int SKY_NIGHT_DESPAWN_ODDS = 400;

	/** Client-side wing animation fallback (vanilla-style flap counter, used when no flight pose is active). */
	public float flap;
	public float oFlap;
	/** Client-side eased lean, degrees (positive = to the right). */
	public float lean;
	public float oLean;
	/** Client-side eased pecking weight: 0 upright .. 1 pecking. */
	public float peck;
	public float oPeck;

	public Songbird(final EntityType<? extends Songbird> type, final Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Mob.createMobAttributes()
			.add(Attributes.MAX_HEALTH, 3.0)
			.add(Attributes.FLYING_SPEED, 0.4)
			.add(Attributes.MOVEMENT_SPEED, 0.2)
			.add(Attributes.FOLLOW_RANGE, 16.0);
	}

	public static boolean checkSongbirdSpawnRules(final EntityType<Songbird> type, final LevelAccessor level, final EntitySpawnReason reason,
		final BlockPos pos, final RandomSource random) {
		if (!level.getBlockState(pos.below()).is(BlockTags.PARROTS_SPAWNABLE_ON) || level.getRawBrightness(pos, 0) <= 8) {
			return false;
		}
		// Natural spawns only by day.
		boolean natural = reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION;
		return !natural || level instanceof ServerLevelAccessor server && server.getLevel().isBrightOutside();
	}

	// ------------------------------------------------------------------------------------------------ FabulousBird

	@Override
	public BirdProfile fabulousbirds$profile() {
		return BirdProfile.SONGBIRD;
	}

	// ------------------------------------------------------------------------------------------------ setup

	@Override
	protected void registerGoals() {
		BirdGoals.registerSongbird(this, this.goalSelector);
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_VARIANT, 0);
		entityData.define(DATA_LEAN, (byte) 0);
		entityData.define(DATA_PECKING, false);
	}

	public boolean isPecking() {
		return this.entityData.get(DATA_PECKING);
	}

	/** Start or stop a bout of quick pecks at the ground (the client draws them). */
	@Override
	public void setPecking(final boolean pecking) {
		if (this.entityData.get(DATA_PECKING) != pecking) {
			this.entityData.set(DATA_PECKING, pecking);
		}
	}

	/** Lean to one side while scanning the ground (-1 left, 0 upright, 1 right). */
	public void setLean(final int side) {
		byte value = (byte) Integer.signum(side);
		if (this.entityData.get(DATA_LEAN) != value) {
			this.entityData.set(DATA_LEAN, value);
		}
	}

	/** 0..7, see {@link SongbirdVariant}. */
	public int getVariant() {
		return this.entityData.get(DATA_VARIANT);
	}

	public void setVariant(final int variant) {
		this.entityData.set(DATA_VARIANT, SongbirdVariant.sanitize(variant));
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Variant", this.getVariant());
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setVariant(input.getIntOr("Variant", 0));
	}

	@Override
	public int getMaxSpawnClusterSize() {
		return FabulousBirdsConfig.get().songbirds.groupSizeMax; // largest group per natural spawn (vanilla: 4)
	}

	/** Sky flocks have their own despawn rules; everything else as for every {@link WildBird}. */
	@Override
	public void checkDespawn() {
		if (this.fabulousbirds$brain().skyFlock && !this.isPersistenceRequired()) {
			this.checkSkyFlockDespawn();
			return;
		}
		super.checkDespawn();
	}

	/**
	 * Sky-flock birds don't count toward the ambient mob cap (a flock of 24 would otherwise block all songbird and bat
	 * spawning around the player), so vanilla treats them as persistent; {@link #checkSkyFlockDespawn} despawns them.
	 */
	@Override
	public boolean requiresCustomPersistence() {
		return super.requiresCustomPersistence() || this.fabulousbirds$brain().skyFlock;
	}

	/**
	 * Sky flocks fly ~50 blocks up, so the distance to players is measured horizontally: within 96 blocks of one they
	 * stay; further out they despawn at random after 30 s (like other mobs), and beyond 160 at once. At night they
	 * leave anyway: each bird despawns at random, about 20 seconds on average, however close the players are. A bird
	 * that has seen the night keeps leaving by day too: sleeping skips most of the dark, and the rest of the flock
	 * would otherwise stay all the next day, a small flock that still keeps new ones from appearing.
	 */
	private void checkSkyFlockDespawn() {
		double nearest = Double.MAX_VALUE;
		for (Player player : this.level().players()) {
			if (!player.isSpectator()) {
				double dx = player.getX() - this.getX();
				double dz = player.getZ() - this.getZ();
				nearest = Math.min(nearest, dx * dx + dz * dz);
			}
		}
		if (nearest == Double.MAX_VALUE) {
			return;
		}
		BirdBrain brain = this.fabulousbirds$brain();
		if (this.skyIsDark()) {
			brain.skyLeaving = true; // and it keeps leaving when the night is slept through
		}
		if (brain.skyLeaving && this.random.nextInt(SKY_NIGHT_DESPAWN_ODDS) == 0) {
			this.discard(); // the flock leaves, even with a player right below (about 20 s per bird on average)
			return;
		}
		if (nearest > SKY_DESPAWN_DISTANCE * SKY_DESPAWN_DISTANCE) {
			this.discard();
		} else if (nearest < SKY_KEEP_DISTANCE * SKY_KEEP_DISTANCE) {
			this.noActionTime = 0;
		} else if (this.noActionTime > 600 && this.random.nextInt(800) == 0) {
			this.discard();
		}
	}

	/** Night (or a thunderstorm) by the bed rule; the gametests' phase override counts too. */
	private boolean skyIsDark() {
		RoutineClock.Phase override = this.fabulousbirds$brain().phaseOverride;
		return override != null ? override == RoutineClock.Phase.NIGHT : this.level().isDarkOutside();
	}

	/** A flock shares one variant: one per natural spawn attempt, otherwise one per new flock. */
	@Override
	public @Nullable SpawnGroupData finalizeSpawn(final ServerLevelAccessor level, final DifficultyInstance difficulty, final EntitySpawnReason reason,
		@Nullable SpawnGroupData groupData) {
		groupData = super.finalizeSpawn(level, difficulty, reason, groupData);
		int variant;
		if (groupData instanceof FlockGroupData flock) {
			variant = flock.variant;
		} else {
			// One natural spawn attempt runs up to three packs; they all share the attempt's variant.
			variant = SongbirdVariant.forSpawnAttempt(level.getRandom());
			groupData = new FlockGroupData(variant);
		}
		this.setVariant(variant);
		return groupData;
	}

	public static final class FlockGroupData implements SpawnGroupData {
		final int variant;

		public FlockGroupData(final int variant) {
			this.variant = variant;
		}
	}

	// ------------------------------------------------------------------------------------------------ ticking

	@Override
	protected void animationTick() {
		this.oFlap = this.flap;
		this.flap += this.onGround() ? 0 : 1.6F;
		this.oLean = this.lean;
		this.lean += (this.entityData.get(DATA_LEAN) * 18.0F - this.lean) * 0.25F;
		this.oPeck = this.peck;
		this.peck += ((this.entityData.get(DATA_PECKING) && this.onGround() ? 1.0F : 0.0F) - this.peck) * 0.35F;
	}

	// ------------------------------------------------------------------------------------------------ sounds

	@Override
	public @Nullable SoundEvent getAmbientSound() {
		if (Birds.quietNow(this)) {
			return null; // silent at night
		}
		if (this.fabulousbirds$resting() || RoutineClock.phase(this.level(), this.fabulousbirds$brain()) == RoutineClock.Phase.NIGHT) {
			return this.random.nextInt(6) == 0 ? ModSounds.SONGBIRD_CHIRP : null; // mostly quiet while roosting
		}
		return this.random.nextInt(3) == 0 ? ModSounds.SONGBIRD_CHIRP : ModSounds.SONGBIRD_SONG;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 160;
	}

	@Override
	public void playAlarm() {
		if (!this.isSilent() && !Birds.quietNow(this)) {
			this.playSound(ModSounds.SONGBIRD_ALARM, this.getSoundVolume(), this.getVoicePitch());
		}
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return ModSounds.SONGBIRD_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return ModSounds.SONGBIRD_DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 0.6F;
	}

	@Override
	protected void playFlapSound() {
		this.playSound(ModSounds.SONGBIRD_FLAP, 0.12F, 0.9F + this.random.nextFloat() * 0.3F);
	}
}
