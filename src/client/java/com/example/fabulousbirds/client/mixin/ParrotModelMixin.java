package com.example.fabulousbirds.client.mixin;

import com.example.fabulousbirds.client.BirdPose;
import com.example.fabulousbirds.client.BirdRenderData;
import net.minecraft.client.model.animal.parrot.ParrotModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.ParrotRenderState;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wing, leg, tail and head poses for flight, blended by the mode weights:
 * <ul>
 *   <li>glide: wings held out, legs tucked</li>
 *   <li>flap: a figure-of-eight stroke</li>
 *   <li>dive: wings half folded back</li>
 *   <li>hover: fast strokes, tail fanned down</li>
 *   <li>flare: wings swept forward, legs reaching out</li>
 * </ul>
 * The head is counter-rotated so it stays level, the way a bird's head does. The vanilla pose is the
 * starting point (the model resets it before setupAnim), so an inactive pose leaves the parrot vanilla.
 */
@Mixin(ParrotModel.class)
abstract class ParrotModelMixin {
	@Shadow @Final private ModelPart tail;
	@Shadow @Final private ModelPart leftWing;
	@Shadow @Final private ModelPart rightWing;
	@Shadow @Final private ModelPart head;
	@Shadow @Final private ModelPart leftLeg;
	@Shadow @Final private ModelPart rightLeg;

	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/ParrotRenderState;)V", at = @At("TAIL"))
	private void fabulousbirds$flightPose(final ParrotRenderState state, final CallbackInfo ci) {
		BirdPose pose = ((BirdRenderData) state).fabulousbirds$pose();
		if (!pose.active || state.pose != ParrotModel.Pose.FLYING) {
			return;
		}
		float a = pose.air;
		float sum = pose.glide + pose.flap + pose.flare + pose.hover + pose.dive;
		float norm = sum > 1.0E-3F ? 1.0F / Math.max(sum, 1.0F) : 0;
		float g = pose.glide * norm;
		float f = pose.flap * norm;
		float fl = pose.flare * norm;
		float h = pose.hover * norm;
		float d = pose.dive * norm;
		float stroke = 0.5F + 0.5F * Mth.sin(pose.beat);
		float sweep = Mth.cos(pose.beat);

		// Spread (zRot, outward from the body) and sweep (xRot, forward/back) per mode.
		float spread = g * 1.68F
			+ f * (0.25F + 1.25F * pose.power * stroke)
			+ d * 0.55F
			+ h * (0.4F + 1.3F * stroke)
			+ fl * (1.25F + 0.3F * stroke);
		float sweepRot = g * 0.2F + f * 0.25F * sweep + d * -0.35F + h * 0.5F * sweep + fl * 0.9F;
		float vanillaSpreadL = -this.leftWing.zRot;
		float vanillaSpreadR = this.rightWing.zRot;
		this.leftWing.zRot = -Mth.lerp(a, vanillaSpreadL, spread);
		this.rightWing.zRot = Mth.lerp(a, vanillaSpreadR, spread);
		this.leftWing.xRot += a * sweepRot;
		this.rightWing.xRot += a * sweepRot;

		// Legs: tucked back in flight, reaching forward in the flare.
		float leg = (g + f + d) * 0.9F + h * 0.2F - fl * 1.1F;
		this.leftLeg.xRot += a * leg;
		this.rightLeg.xRot += a * leg;

		// Tail: trailing in cruise, fanned down to brake.
		this.tail.xRot += a * ((g + f + d) * 0.35F - (h + fl) * 0.45F);

		// Head stays level against body tilt and bank.
		this.head.xRot -= a * pose.tilt() * Mth.DEG_TO_RAD;
		this.head.zRot -= a * pose.rollDegrees() * 0.7F * Mth.DEG_TO_RAD;
	}
}
