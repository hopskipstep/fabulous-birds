package com.example.fabulousbirds.client.seagull;

import com.example.fabulousbirds.client.BirdPose;
import net.minecraft.client.renderer.entity.state.HoldingEntityRenderState;

public class SeagullRenderState extends HoldingEntityRenderState {
	public boolean resting;
	public boolean flying;
	/** On the water (floating, not diving). */
	public boolean swimming;
	/** 0 on the ground (wings folded) .. 1 in the air (wings spread), eased over a few ticks. */
	public float air;
	/** Fallback wingbeat phase (when no flight pose is active). */
	public float flap;
	/** 0 upright .. 1 pecking (eased). */
	public float peck;
	/** Per-bird seed so neighbouring birds don't peck in step. */
	public int peckSeed;
	/** 0 beak closed .. 1 open. */
	public float gape;
	/** 0 .. 1: running over the water on take-off. */
	public float patter;
	public final BirdPose pose = new BirdPose();
}
