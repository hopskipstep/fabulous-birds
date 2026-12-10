package com.example.fabulousbirds.visual;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.flight.FlightMode;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * Client-side flight pose of one parrot, updated every client tick. It is in the common source set because
 * it is plain math, ticked from the parrot's {@code aiStep}.
 *
 * <ul>
 *   <li>Bank and path pitch come from the parrot's interpolated positions, the motion the client actually
 *       draws, so the pose always matches the path on screen. They pass through critically damped springs.</li>
 *   <li>Which pose to show (flap, glide, flare, ...) comes from the server's flight-state packets when the
 *       server runs the mod. Otherwise a gentle fallback is inferred from the motion.</li>
 * </ul>
 */
public final class BirdVisualState {
	/** Set by the client when the server announced the mod (reset on disconnect). */
	public static volatile boolean serverHasMod;
	public static volatile float serverGravity = 0.0245F;

	// ---- server state
	private FlightMode serverMode = FlightMode.GROUNDED;
	private float serverPower;
	private boolean hasServerState;

	// ---- estimator
	private boolean init;
	private double fvx;
	private double fvy;
	private double fvz;
	private double heading;
	private double omega;

	// ---- outputs (current and previous tick, for partial-tick lerp)
	public float bank, oBank;
	public float pitch, oPitch;
	private float bankVel;
	private float pitchVel;
	public float air, oAir;
	public float glide, oGlide;
	public float flap, oFlap;
	public float flare, oFlare;
	public float hover, oHover;
	public float dive, oDive;
	public float beat, oBeat;
	public float power, oPower;
	/** In the air (not standing, resting, riding or swimming), as seen by this client. */
	public boolean airborne;
	/** True when the full flight poses are allowed (mod on the server, or fallback "full"). */
	public boolean fullPose;

	/** The flight mode last announced by the server (GROUNDED if none). */
	public FlightMode serverMode() {
		return this.hasServerState ? this.serverMode : FlightMode.GROUNDED;
	}

	public void setServerState(final int modeOrdinal, final int power) {
		FlightMode[] modes = FlightMode.values();
		this.serverMode = modes[Math.max(0, Math.min(modes.length - 1, modeOrdinal))];
		this.serverPower = power / 40.0F;
		this.hasServerState = true;
	}

	/**
	 * Whether something solid is right under the bird's feet. Only a thin slab below the feet, inset from the sides,
	 * is checked: client positions arrive rounded to 1/4096 block, so a bird flying flush along a wall sits a hair
	 * inside it, and testing the whole (lowered) box counted the wall as ground — the bird then showed the ground
	 * pose and seemed to slide along the wall.
	 */
	public static boolean somethingUnderFeet(final Mob bird) {
		return somethingUnderFeet(bird, bird.getBoundingBox());
	}

	/** {@link #somethingUnderFeet(Mob)} for a given box (the tests use it with client-rounded positions). */
	public static boolean somethingUnderFeet(final Mob bird, final AABB box) {
		double inset = 0.02;
		AABB feet = new AABB(box.minX + inset, box.minY - 0.06, box.minZ + inset, box.maxX - inset, box.minY + 0.01, box.maxZ - inset);
		return !bird.level().noCollision(bird, feet);
	}

	public void clientTick(final Mob parrot) {
		this.oBank = this.bank;
		this.oPitch = this.pitch;
		this.oAir = this.air;
		this.oGlide = this.glide;
		this.oFlap = this.flap;
		this.oFlare = this.flare;
		this.oHover = this.hover;
		this.oDive = this.dive;
		this.oBeat = this.beat;
		this.oPower = this.power;

		FabulousBirdsConfig.Client cfg = FabulousBirdsConfig.get().client;
		String fallback = cfg.vanillaServerFallback;
		boolean modded = serverHasMod;
		this.fullPose = modded || "full".equals(fallback);
		boolean enabled = cfg.visuals && (modded || !"off".equals(fallback));

		// Velocity from the positions actually drawn, lightly filtered.
		double vx = parrot.getX() - parrot.xo;
		double vy = parrot.getY() - parrot.yo;
		double vz = parrot.getZ() - parrot.zo;
		if (!this.init) {
			this.fvx = vx;
			this.fvy = vy;
			this.fvz = vz;
			this.init = true;
		}
		this.fvx += (vx - this.fvx) * 0.35;
		this.fvy += (vy - this.fvy) * 0.35;
		this.fvz += (vz - this.fvz) * 0.35;
		double vh = Math.sqrt(this.fvx * this.fvx + this.fvz * this.fvz);
		double newHeading = vh > 0.02 ? Math.atan2(-this.fvx, this.fvz) : this.heading;
		double dPsi = Mth.wrapDegrees(Math.toDegrees(newHeading - this.heading));
		this.heading = newHeading;
		this.omega += (Math.toRadians(dPsi) - this.omega) * 0.3;

		// A bird that has not moved since it was sent to this client never got an on-ground flag, so also check for
		// something solid right under its feet.
		boolean supported = parrot.onGround() || somethingUnderFeet(parrot);
		// A gull under water after a plunge keeps its dive pose; one running over the water to take off is flying.
		boolean plunging = modded && this.hasServerState
			&& (this.serverMode == FlightMode.PLUNGE || this.serverMode == FlightMode.TAKEOFF && parrot.isInWater());
		this.airborne = plunging || !supported && !parrot.isPassenger() && !Birds.resting(parrot) && !parrot.isInWater();
		boolean airborne = enabled && this.airborne;
		FlightMode mode;
		if (modded && this.hasServerState) {
			mode = this.serverMode;
			airborne &= mode.airborne() || plunging;
		} else {
			mode = vy < -0.05 ? FlightMode.GLIDE : FlightMode.FLAP; // fallback guess from the motion
		}

		float maxBank = (float) (this.fullPose ? cfg.maxBankDeg : Math.min(25, cfg.maxBankDeg));
		// A gull's plunge dive goes down at ~70°: let the body follow it (other birds' dives stay within 50°).
		boolean plungeDive = mode == FlightMode.DIVE && Birds.profile(parrot).swims();
		float maxPitch = this.fullPose ? (plungeDive ? 80 : 50) : 20;
		float bankTarget = 0;
		float pitchTarget = 0;
		if (airborne) {
			double g = serverGravity > 0 ? serverGravity : 0.0245;
			bankTarget = (float) Math.clamp(Math.toDegrees(Math.atan(vh * this.omega / g)), -maxBank, maxBank);
			pitchTarget = (float) Math.clamp(Math.toDegrees(Math.atan2(this.fvy, Math.max(vh, 0.02))), -maxPitch, maxPitch);
		}
		float w = (float) cfg.springOmega;
		float aBank = w * w * (bankTarget - this.bank) - 2 * w * this.bankVel;
		this.bankVel += aBank;
		this.bank += this.bankVel;
		float aPitch = w * w * (pitchTarget - this.pitch) - 2 * w * this.pitchVel;
		this.pitchVel += aPitch;
		this.pitch += this.pitchVel;

		// Pose weights ease toward the current mode.
		float tGlide = 0;
		float tFlap = 0;
		float tFlare = 0;
		float tHover = 0;
		float tDive = 0;
		if (airborne) {
			switch (mode) {
				case GLIDE, SOAR -> tGlide = 1;
				case DIVE, PLUNGE -> tDive = 1;
				case FLARE -> tFlare = 1;
				case HOVER, FLUTTER, SETTLE -> tHover = 1;
				default -> tFlap = 1;
			}
		}
		this.air = ease(this.air, airborne ? 1 : 0, 0.25F);
		this.glide = ease(this.glide, tGlide, 0.25F);
		this.flap = ease(this.flap, tFlap, 0.35F);
		this.flare = ease(this.flare, tFlare, 0.35F);
		this.hover = ease(this.hover, tHover, 0.3F);
		this.dive = ease(this.dive, tDive, 0.25F);
		float targetPower = modded && this.hasServerState ? Math.max(0.6F, Math.min(1.5F, this.serverPower)) : 1.0F;
		this.power = ease(this.power, targetPower, 0.2F);

		// Wingbeat phase: fast when flapping or hovering, held when gliding.
		float rate = 1.25F * (0.7F + 0.3F * this.power) * (this.flap + this.flare * 0.6F) + 1.9F * this.hover;
		this.beat += rate;
		if (this.beat > (float) (Math.PI * 2000)) {
			this.beat -= (float) (Math.PI * 2000);
			this.oBeat -= (float) (Math.PI * 2000);
		}
	}

	private static float ease(final float value, final float target, final float rate) {
		float d = target - value;
		return Math.abs(d) <= rate ? target : value + Math.signum(d) * rate;
	}
}
