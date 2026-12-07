package com.example.fabulousbirds.mixin;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.flight.BirdFlightControl;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Airborne parrots move by {@link BirdFlightControl#travel()} instead of vanilla air physics. */
@Mixin(LivingEntity.class)
abstract class LivingEntityTravelMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void fabulousbirds$birdFlight(final Vec3 input, final CallbackInfo ci) {
		if (this instanceof FabulousBird parrot) {
			BirdFlightControl flight = parrot.fabulousbirds$flight();
			if (flight != null && !((LivingEntity) (Object) this).level().isClientSide() && flight.travel()) {
				ci.cancel();
			}
		}
	}

	@Inject(method = "travel", at = @At("TAIL"))
	private void fabulousbirds$afterVanillaTravel(final Vec3 input, final CallbackInfo ci) {
		if (this instanceof FabulousBird parrot) {
			BirdFlightControl flight = parrot.fabulousbirds$flight();
			if (flight != null && !((LivingEntity) (Object) this).level().isClientSide()) {
				flight.afterVanillaTravel();
			}
		}
	}
}
