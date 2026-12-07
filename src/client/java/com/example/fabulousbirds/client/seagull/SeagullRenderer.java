package com.example.fabulousbirds.client.seagull;

import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.client.BirdPose;
import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.visual.BirdVisualState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.HoldingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** Renders the user's Blockbench seagull. Tilt and bank in flight come from the shared {@link BirdPose}. */
public class SeagullRenderer extends MobRenderer<Seagull, SeagullRenderState, SeagullModel> {
	private static final Identifier TEXTURE = FabulousBirds.id("textures/entity/seagull.png");
	/** Body centre height above the feet, blocks. */
	private static final float PIVOT = 0.25F;

	public SeagullRenderer(final EntityRendererProvider.Context context) {
		super(context, new SeagullModel(context.bakeLayer(SeagullModel.LAYER)), 0.25F);
		this.addLayer(new SeagullHeldItemLayer(this));
	}

	/**
	 * Nose-down tilt for this (horizontal-bodied) model: level in cruise, up in the flare. A dive needs no extra tilt:
	 * the steep flight path already pitches the body down.
	 */
	static float tilt(final BirdPose pose) {
		return pose.tilt(0, 4, 5, -20, -30);
	}

	@Override
	public Identifier getTextureLocation(final SeagullRenderState state) {
		return TEXTURE;
	}

	@Override
	public SeagullRenderState createRenderState() {
		return new SeagullRenderState();
	}

	@Override
	public void extractRenderState(final Seagull entity, final SeagullRenderState state, final float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		HoldingEntityRenderState.extractHoldingEntityRenderState(entity, state, this.itemModelResolver);
		BirdVisualState visual = entity.fabulousbirds$visual();
		state.resting = entity.fabulousbirds$resting();
		state.flying = visual.airborne;
		FlightMode mode = visual.serverMode();
		state.swimming = entity.isInWater() && mode != FlightMode.PLUNGE;
		state.air = FabulousBirdsConfig.get().client.visuals ? Mth.lerp(partialTicks, visual.oAir, visual.air) : (state.flying ? 1.0F : 0.0F);
		state.flap = (entity.tickCount + partialTicks) * 1.2F;
		state.peck = Mth.lerp(partialTicks, entity.oPeck, entity.peck);
		state.peckSeed = entity.getId();
		state.gape = Mth.lerp(partialTicks, entity.oGape, entity.gape);
		state.patter = mode == FlightMode.TAKEOFF && entity.isInWater() ? 1.0F : 0.0F;
		if (state.flying && FabulousBirdsConfig.get().client.visuals) {
			state.pose.fill(visual, partialTicks);
		} else {
			state.pose.active = false;
		}
	}

	@Override
	protected void setupRotations(final SeagullRenderState state, final PoseStack poseStack, final float bodyRot, final float entityScale) {
		super.setupRotations(state, poseStack, bodyRot, entityScale);
		BirdPose pose = state.pose;
		if (state.deathTime > 0 || !state.flying || !pose.active) {
			return;
		}
		poseStack.translate(0.0F, PIVOT, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -tilt(pose));
		poseStack.rotateDegrees(Axis.ZP, -pose.rollDegrees());
		poseStack.translate(0.0F, -PIVOT, 0.0F);
	}
}
