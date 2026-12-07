package com.example.fabulousbirds.client.mixin;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.client.BirdRenderData;
import net.minecraft.client.model.animal.parrot.ParrotModel;
import net.minecraft.client.renderer.entity.ParrotRenderer;
import net.minecraft.client.renderer.entity.state.ParrotRenderState;
import net.minecraft.world.entity.animal.parrot.Parrot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Copies the parrot's smoothed flight pose onto its render state. */
@Mixin(ParrotRenderer.class)
abstract class ParrotRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/animal/parrot/Parrot;Lnet/minecraft/client/renderer/entity/state/ParrotRenderState;F)V",
		at = @At("TAIL"))
	private void fabulousbirds$extractPose(final Parrot entity, final ParrotRenderState state, final float partialTicks, final CallbackInfo ci) {
		if (!FabulousBirdsConfig.get().client.visuals || state.pose != ParrotModel.Pose.FLYING || !(entity instanceof FabulousBird parrot)) {
			return;
		}
		((BirdRenderData) state).fabulousbirds$pose().fill(parrot.fabulousbirds$visual(), partialTicks);
	}
}
