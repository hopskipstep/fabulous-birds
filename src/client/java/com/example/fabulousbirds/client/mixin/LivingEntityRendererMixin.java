package com.example.fabulousbirds.client.mixin;

import com.example.fabulousbirds.client.BirdPose;
import com.example.fabulousbirds.client.BirdRenderData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.ParrotRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tilts and banks a flying parrot's whole model around its body centre. This runs after the yaw rotation and
 * before the model's (-1, -1, 1) flip: forward is -Z, up is +Y, right is +X.
 */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	/** Body centre height above the feet, blocks. */
	@Unique
	private static final float PIVOT = 0.32F;

	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
		at = @At("TAIL"))
	private void fabulousbirds$flightAttitude(final LivingEntityRenderState state, final PoseStack poseStack, final float bodyRot,
		final float entityScale, final CallbackInfo ci) {
		if (!(state instanceof ParrotRenderState) || state.deathTime > 0 || state.isUpsideDown) {
			return;
		}
		BirdPose pose = ((BirdRenderData) state).fabulousbirds$pose();
		if (!pose.active) {
			return;
		}
		poseStack.translate(0.0F, PIVOT, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -pose.tilt()); // nose down (positive X rotation raises the nose)
		poseStack.rotateDegrees(Axis.ZP, -pose.rollDegrees()); // right wing down in a right turn
		poseStack.translate(0.0F, -PIVOT, 0.0F);
	}
}
