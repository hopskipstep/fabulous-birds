package com.example.fabulousbirds.entity;

import com.example.fabulousbirds.BirdHooks;
import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdNavigation;
import com.example.fabulousbirds.visual.BirdVisualState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A wild ambient bird of this mod (songbird, woodpecker): it flies with the Fabulous Birds flight control and
 * goals, never takes fall damage, is drawn from far away and stays while a player is within 64 blocks.
 */
public abstract class WildBird extends AmbientCreature implements FabulousBird {
	private static final EntityDataAccessor<Boolean> DATA_RESTING = SynchedEntityData.defineId(WildBird.class, EntityDataSerializers.BOOLEAN);

	/** Wild birds never despawn within this many blocks of a player (the ambient category default is 32). */
	protected static final double KEEP_DISTANCE = 64.0;

	private @Nullable BirdBrain brain;
	private @Nullable BirdVisualState visual;
	private float nextFlap = 1.0F;

	protected WildBird(final EntityType<? extends WildBird> type, final Level level) {
		super(type, level);
		this.moveControl = new BirdFlightControl(this);
		this.setPathfindingMalus(PathType.FIRE_IN_NEIGHBOR, -1.0F);
		this.setPathfindingMalus(PathType.FIRE, -1.0F);
		this.setPathfindingMalus(PathType.COCOA, -1.0F);
	}

	// ------------------------------------------------------------------------------------------------ FabulousBird

	@Override
	public @Nullable BirdFlightControl fabulousbirds$flight() {
		return this.moveControl instanceof BirdFlightControl control ? control : null;
	}

	@Override
	public BirdBrain fabulousbirds$brain() {
		if (this.brain == null) {
			this.brain = new BirdBrain();
		}
		return this.brain;
	}

	@Override
	public BirdVisualState fabulousbirds$visual() {
		if (this.visual == null) {
			this.visual = new BirdVisualState();
		}
		return this.visual;
	}

	@Override
	public boolean fabulousbirds$resting() {
		return this.entityData.get(DATA_RESTING);
	}

	@Override
	public void fabulousbirds$setResting(final boolean resting) {
		this.entityData.set(DATA_RESTING, resting);
	}

	// ------------------------------------------------------------------------------------------------ setup

	@Override
	protected PathNavigation createNavigation(final Level level) {
		BirdNavigation navigation = new BirdNavigation(this, level);
		navigation.setCanOpenDoors(false);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(DATA_RESTING, false);
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Resting", this.fabulousbirds$resting());
		this.fabulousbirds$brain().save(output);
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.fabulousbirds$setResting(input.getBooleanOr("Resting", false));
		this.fabulousbirds$brain().load(input);
	}

	/**
	 * Within {@link #KEEP_DISTANCE} of a player the bird stays and its idle timer resets (vanilla does that only
	 * inside 32 blocks). Further out the vanilla rules apply: random despawning after 30 s, instant beyond 128.
	 */
	@Override
	public void checkDespawn() {
		if (!this.isPersistenceRequired() && !this.requiresCustomPersistence()) {
			Player player = this.level().getNearestPlayer(this, -1.0);
			if (player != null && player.distanceToSqr(this) < KEEP_DISTANCE * KEEP_DISTANCE) {
				this.noActionTime = 0;
				return;
			}
		}
		super.checkDespawn();
	}

	// ------------------------------------------------------------------------------------------------ ticking

	@Override
	public void aiStep() {
		super.aiStep();
		this.animationTick();
		BirdHooks.afterAiStep(this);
	}

	/** Per-tick client animation state (both sides call it; the fields are only read on the client). */
	protected void animationTick() {
	}

	@Override
	public boolean hurtServer(final ServerLevel level, final DamageSource source, final float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt) {
			this.fabulousbirds$setResting(false);
			BirdHooks.afterHurt(this, level, source);
		}
		return hurt;
	}

	@Override
	protected void checkFallDamage(final double ya, final boolean onGround, final BlockState onState, final BlockPos pos) {
	}

	@Override
	public boolean causeFallDamage(final double fallDistance, final float damageModifier, final DamageSource damageSource) {
		return false;
	}

	/** Drawn from far away (config {@code client.render_distance}), not just the ~21 blocks its size would give. */
	@Override
	public boolean shouldRenderAtSqrDistance(final double distanceSqr) {
		return super.shouldRenderAtSqrDistance(distanceSqr) || Birds.withinRenderDistance(distanceSqr);
	}

	@Override
	public boolean isPushable() {
		return true;
	}

	@Override
	protected void playStepSound(final BlockPos pos, final BlockState blockState) {
	}

	// ------------------------------------------------------------------------------------------------ wing sounds

	@Override
	protected boolean isFlapping() {
		BirdFlightControl flight = this.fabulousbirds$flight();
		return flight != null && flight.airborne() && flight.mode().flapping() && this.flyDist > this.nextFlap && !Birds.quietNow(this);
	}

	@Override
	protected void onFlap() {
		this.playFlapSound();
		this.nextFlap = this.flyDist + 0.6F;
	}

	/** One wingbeat sound. */
	protected abstract void playFlapSound();

	// ------------------------------------------------------------------------------------------------ goal hooks

	/** Start or stop a bout of quick pecks at the ground (the client draws them); birds that don't peck ignore it. */
	public void setPecking(final boolean pecking) {
	}

	/** The alarm call when startled. */
	public void playAlarm() {
	}
}
