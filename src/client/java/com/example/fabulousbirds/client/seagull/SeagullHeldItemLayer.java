package com.example.fabulousbirds.client.seagull;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** The fish (or stolen bread) in the gull's beak, lying flat across it (drawn the way vanilla's fox draws its held item). */
public class SeagullHeldItemLayer extends RenderLayer<SeagullRenderState, SeagullModel> {
	public SeagullHeldItemLayer(final RenderLayerParent<SeagullRenderState, SeagullModel> parent) {
		super(parent);
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final SeagullRenderState state,
		final float yRot, final float xRot) {
		if (state.heldItem.isEmpty()) {
			return;
		}
		poseStack.pushPose();
		this.getParentModel().translateToBeak(poseStack);
		// Gripped between the beak halves near the tip, lying flat (its flat side up), lengthwise along the beak.
		poseStack.translate(0.0F, 0.5F / 16.0F, -2.8F / 16.0F);
		poseStack.rotateDegrees(Axis.ZP, 90.0F);
		poseStack.rotateDegrees(Axis.YP, 90.0F);
		poseStack.rotateDegrees(Axis.ZP, 200.0F);
		poseStack.scale(0.8F, 0.8F, 0.8F);
		state.heldItem.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
	}
}
