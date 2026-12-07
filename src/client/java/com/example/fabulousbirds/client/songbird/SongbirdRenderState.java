package com.example.fabulousbirds.client.songbird;

import com.example.fabulousbirds.client.BirdPose;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

public class SongbirdRenderState extends LivingEntityRenderState {
	/** 0..7, which texture. */
	public int variant;
	public boolean resting;
	public boolean flying;
	/** 0 on the ground (wings folded) .. 1 in the air (wings spread), eased over a few ticks. */
	public float air;
	/** Sideways lean while scanning the ground, degrees (positive = right). */
	public float lean;
	/** Fallback wingbeat phase (when no flight pose is active). */
	public float flap;
	/** 0 upright .. 1 pecking (eased); while pecking the model draws rapid pecks. */
	public float peck;
	/** Per-bird seed so neighbouring birds don't peck in step. */
	public int peckSeed;
	public final BirdPose pose = new BirdPose();
}
