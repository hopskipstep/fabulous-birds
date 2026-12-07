package com.example.fabulousbirds.client.mixin;

import com.example.fabulousbirds.client.BirdPose;
import com.example.fabulousbirds.client.BirdRenderData;
import net.minecraft.client.renderer.entity.state.ParrotRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Render states are created fresh every frame, so a new state starts with an inactive (vanilla) pose. */
@Mixin(ParrotRenderState.class)
abstract class ParrotRenderStateMixin implements BirdRenderData {
	@Unique
	private final BirdPose fabulousbirds$pose = new BirdPose();

	@Override
	public BirdPose fabulousbirds$pose() {
		return this.fabulousbirds$pose;
	}
}
