package com.example.fabulousbirds.client.songbird;

import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.client.BirdPose;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.entity.SongbirdVariant;
import com.example.fabulousbirds.visual.BirdVisualState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Renders the Blockbench songbird with the texture of its variant (eight hand-painted looks). Tilt and bank in
 * flight come from the shared {@link BirdPose}.
 */
public class SongbirdRenderer extends MobRenderer<Songbird, SongbirdRenderState, SongbirdModel> {
	private static final Identifier[] TEXTURES = new Identifier[SongbirdVariant.COUNT];

	static {
		for (int i = 0; i < TEXTURES.length; i++) {
			TEXTURES[i] = FabulousBirds.id("textures/entity/songbird/variant_" + i + ".png");
		}
	}
	/** Body centre height above the feet, blocks. */
	private static final float PIVOT = 0.25F;

	public SongbirdRenderer(final EntityRendererProvider.Context context) {
		super(context, new SongbirdModel(context.bakeLayer(SongbirdModel.LAYER)), 0.15F);
	}

	/** Nose-down tilt for this (horizontal) model: level in cruise, more upright when hovering or flaring. */
	static float tilt(final BirdPose pose) {
		return pose.tilt(0, 5, 25, -25, -35);
	}

	@Override
	public Identifier getTextureLocation(final SongbirdRenderState state) {
		return TEXTURES[SongbirdVariant.sanitize(state.variant)];
	}

	@Override
	public SongbirdRenderState createRenderState() {
		return new SongbirdRenderState();
	}

	@Override
	public void extractRenderState(final Songbird entity, final SongbirdRenderState state, final float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.variant = entity.getVariant();
		state.resting = entity.fabulousbirds$resting();
		state.flying = entity.fabulousbirds$visual().airborne;
		BirdVisualState visual = entity.fabulousbirds$visual();
		state.air = FabulousBirdsConfig.get().client.visuals ? Mth.lerp(partialTicks, visual.oAir, visual.air) : (state.flying ? 1.0F : 0.0F);
		state.flap = Mth.lerp(partialTicks, entity.oFlap, entity.flap);
		state.lean = Mth.lerp(partialTicks, entity.oLean, entity.lean);
		state.peck = Mth.lerp(partialTicks, entity.oPeck, entity.peck);
		state.peckSeed = entity.getId();
		if (state.flying && FabulousBirdsConfig.get().client.visuals) {
			state.pose.fill(entity.fabulousbirds$visual(), partialTicks);
		}
	}

	@Override
	protected void setupRotations(final SongbirdRenderState state, final PoseStack poseStack, final float bodyRot, final float entityScale) {
		super.setupRotations(state, poseStack, bodyRot, entityScale);
		BirdPose pose = state.pose;
		if (state.deathTime > 0) {
			return;
		}
		if (!state.flying) {
			return; // on the ground the model itself tips and leans the torso (the legs stay upright)
		}
		if (!pose.active) {
			return;
		}
		poseStack.translate(0.0F, PIVOT, 0.0F);
		poseStack.rotateDegrees(Axis.XP, -tilt(pose));
		poseStack.rotateDegrees(Axis.ZP, -pose.rollDegrees());
		poseStack.translate(0.0F, -PIVOT, 0.0F);
	}
}
