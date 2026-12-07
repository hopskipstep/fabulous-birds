package com.example.fabulousbirds.mixin;

import com.example.fabulousbirds.BirdHooks;
import com.example.fabulousbirds.Birds;
import net.minecraft.sounds.SoundEvent;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.ai.BirdGoals;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdNavigation;
import com.example.fabulousbirds.visual.BirdVisualState;
import com.llamalad7.mixinextras.injector.WrapWithCondition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.parrot.ShoulderRidingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Installs bird flight on parrots: the flight move control, the turn-radius-aware navigation, the new goals
 * and per-bird memory. It also removes vanilla's hover-fall damping and makes wingbeat sounds follow the
 * actual flapping.
 */
@Mixin(Parrot.class)
abstract class ParrotMixin extends ShoulderRidingEntity implements FabulousBird {
	@Shadow
	private float nextFlap;

	@Unique
	private @Nullable BirdBrain fabulousbirds$brain;
	@Unique
	private @Nullable BirdVisualState fabulousbirds$visual;

	protected ParrotMixin(final EntityType<? extends ShoulderRidingEntity> type, final Level level) {
		super(type, level);
	}

	@Override
	public @Nullable BirdFlightControl fabulousbirds$flight() {
		return this.moveControl instanceof BirdFlightControl control ? control : null;
	}

	@Override
	public BirdBrain fabulousbirds$brain() {
		if (this.fabulousbirds$brain == null) {
			this.fabulousbirds$brain = new BirdBrain();
		}
		return this.fabulousbirds$brain;
	}

	@Override
	public BirdVisualState fabulousbirds$visual() {
		if (this.fabulousbirds$visual == null) {
			this.fabulousbirds$visual = new BirdVisualState();
		}
		return this.fabulousbirds$visual;
	}

	/** Drawn from far away (config {@code client.render_distance}), not just the ~40 blocks its size would give. */
	@Override
	public boolean shouldRenderAtSqrDistance(final double distanceSqr) {
		return super.shouldRenderAtSqrDistance(distanceSqr) || Birds.withinRenderDistance(distanceSqr);
	}

	@Override
	public boolean fabulousbirds$resting() {
		return this.isInSittingPose();
	}

	@Override
	public void fabulousbirds$setResting(final boolean resting) {
		this.setInSittingPose(resting);
	}

	@Inject(method = "<init>", at = @At("RETURN"))
	private void fabulousbirds$installFlight(final EntityType<? extends Parrot> type, final Level level, final CallbackInfo ci) {
		if (FabulousBirdsConfig.get().enabled) {
			this.moveControl = new BirdFlightControl((Parrot) (Object) this);
		}
	}

	@Inject(method = "createNavigation", at = @At("HEAD"), cancellable = true)
	private void fabulousbirds$birdNavigation(final Level level, final CallbackInfoReturnable<PathNavigation> cir) {
		if (FabulousBirdsConfig.get().enabled) {
			BirdNavigation navigation = new BirdNavigation(this, level);
			navigation.setCanOpenDoors(false);
			navigation.setCanFloat(true);
			cir.setReturnValue(navigation);
		}
	}

	@Inject(method = "registerGoals", at = @At("HEAD"), cancellable = true)
	private void fabulousbirds$birdGoals(final CallbackInfo ci) {
		if (FabulousBirdsConfig.get().enabled && BirdGoals.register((Parrot) (Object) this, this.goalSelector)) {
			ci.cancel();
		}
	}

	/** Vanilla multiplies the fall speed by 0.6 every tick in the air (the "hover-fall"); our physics own that now. */
	@WrapWithCondition(method = "calculateFlapping", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/animal/parrot/Parrot;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
	private boolean fabulousbirds$noHoverFall(final Parrot self, final Vec3 movement) {
		return this.level().isClientSide() || this.fabulousbirds$flight() == null;
	}

	/** Wingbeats are only audible while the bird actually flaps; gliding is silent, and so is everything at night. */
	@Inject(method = "isFlapping", at = @At("HEAD"), cancellable = true)
	private void fabulousbirds$flapSound(final CallbackInfoReturnable<Boolean> cir) {
		if (!this.level().isClientSide() && Birds.quietNow((Parrot) (Object) this)) {
			cir.setReturnValue(false);
			return;
		}
		BirdFlightControl flight = this.fabulousbirds$flight();
		if (flight != null && !this.level().isClientSide() && flight.airborne()) {
			cir.setReturnValue(flight.mode().flapping() && this.flyDist > this.nextFlap);
		}
	}

	/** Quiet nights: no parrot calls at night. */
	@Inject(method = "getAmbientSound", at = @At("HEAD"), cancellable = true)
	private void fabulousbirds$quietCalls(final CallbackInfoReturnable<@Nullable SoundEvent> cir) {
		if (!this.level().isClientSide() && Birds.quietNow((Parrot) (Object) this)) {
			cir.setReturnValue(null);
		}
	}

	/** Quiet nights: no imitating nearby mobs at night (there are plenty of monsters around then). */
	@Inject(method = "imitateNearbyMobs", at = @At("HEAD"), cancellable = true)
	private static void fabulousbirds$quietImitation(final Level level, final net.minecraft.world.entity.Entity entity,
		final CallbackInfoReturnable<Boolean> cir) {
		if (!level.isClientSide() && Birds.quietNight(level)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "aiStep", at = @At("TAIL"))
	private void fabulousbirds$afterAiStep(final CallbackInfo ci) {
		BirdHooks.afterAiStep((Parrot) (Object) this);
	}

	/** Getting hurt startles the flock (the alarm spreads in a wave, see StartleQueue). */
	@Inject(method = "hurtServer", at = @At("RETURN"))
	private void fabulousbirds$startleOnHurt(final ServerLevel level, final DamageSource source, final float damage,
		final CallbackInfoReturnable<Boolean> cir) {
		if (cir.getReturnValueZ()) {
			BirdHooks.afterHurt((Parrot) (Object) this, level, source);
		}
	}

	@Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
	private void fabulousbirds$save(final ValueOutput output, final CallbackInfo ci) {
		this.fabulousbirds$brain().save(output);
	}

	@Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
	private void fabulousbirds$load(final ValueInput input, final CallbackInfo ci) {
		this.fabulousbirds$brain().load(input);
	}
}
