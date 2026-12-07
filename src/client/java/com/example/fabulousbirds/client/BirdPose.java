package com.example.fabulousbirds.client;

import com.example.fabulousbirds.visual.BirdVisualState;
import net.minecraft.util.Mth;

/** The flight pose for one frame, carried on the parrot's render state (see ParrotRenderStateMixin). */
public final class BirdPose {
	/** Nose-down tilt that turns the upright standing model into a horizontal flying body, per mode (degrees). */
	private static final float TILT_GLIDE = 55;
	private static final float TILT_FLAP = 50;
	private static final float TILT_DIVE = 70;
	private static final float TILT_HOVER = 20;
	private static final float TILT_FLARE = -5;

	public boolean active;
	public float air;
	public float glide;
	public float flap;
	public float flare;
	public float hover;
	public float dive;
	/** Bank angle, degrees, positive = turning toward increasing yaw (right). */
	public float bank;
	/** Path angle, degrees, positive = climbing. */
	public float pathPitch;
	public float beat;
	public float power;

	public void fill(final BirdVisualState v, final float pt) {
		this.air = Mth.lerp(pt, v.oAir, v.air);
		this.active = this.air > 0.01F;
		this.glide = Mth.lerp(pt, v.oGlide, v.glide);
		this.flap = Mth.lerp(pt, v.oFlap, v.flap);
		this.flare = Mth.lerp(pt, v.oFlare, v.flare);
		this.hover = Mth.lerp(pt, v.oHover, v.hover);
		this.dive = Mth.lerp(pt, v.oDive, v.dive);
		this.bank = Mth.lerp(pt, v.oBank, v.bank);
		this.pathPitch = Mth.lerp(pt, v.oPitch, v.pitch);
		this.beat = Mth.lerp(pt, v.oBeat, v.beat);
		this.power = Mth.lerp(pt, v.oPower, v.power);
		if (!v.fullPose) {
			// Server without the mod: only a gentle tilt, vanilla wings.
			this.glide = 0;
			this.flap = 0;
			this.flare = 0;
			this.hover = 0;
			this.dive = 0;
		}
	}

	/** Total nose-down tilt of the (upright standing) parrot model, degrees. */
	public float tilt() {
		return this.tilt(TILT_GLIDE, TILT_FLAP, TILT_DIVE, TILT_HOVER, TILT_FLARE);
	}

	/** Total nose-down tilt, degrees, given each mode's tilt for this model, minus the climb angle. */
	public float tilt(final float glideTilt, final float flapTilt, final float diveTilt, final float hoverTilt, final float flareTilt) {
		float sum = this.glide + this.flap + this.flare + this.hover + this.dive;
		float tilt = glideTilt * this.glide + flapTilt * this.flap + diveTilt * this.dive + hoverTilt * this.hover + flareTilt * this.flare;
		float shaped = sum > 1.0E-3F ? tilt / Math.max(sum, 1.0F) : 0;
		return shaped - this.pathPitch * this.air;
	}

	public float rollDegrees() {
		return this.bank * this.air;
	}
}
