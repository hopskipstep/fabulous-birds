package com.example.fabulousbirds.flight;

/**
 * The bird's flight state as a point mass: airspeed, heading, path angle and bank, plus stamina and the
 * current control command. Angles are radians; heading uses Minecraft's yaw convention, so the velocity is
 * {@code V·(−sin ψ·cos γ, sin γ, cos ψ·cos γ)}.
 */
public final class FlightState {
	/** Airspeed, blocks per tick. */
	public double speed;
	/** Heading ψ (yaw), radians. */
	public double heading;
	/** Flight-path angle γ, radians, positive = climbing. */
	public double gamma;
	/** Bank angle φ, radians, positive = turning toward increasing yaw. */
	public double bank;
	/** 0..1: flapping drains it, gliding and resting restore it. */
	public double stamina = 1.0;

	// ---- command, written by the autopilot each tick
	public double bankCmd;
	public double gammaCmd;
	/** Flap thrust in units of {@code flap_accel} (0 = gliding). */
	public double thrust;
	/** Drag multiplier: >1 brakes (flare), <1 streamlined (dive). */
	public double dragMul = 1.0;
	/** Rising air, blocks per tick, added to vertical velocity (thermals). */
	public double lift;
	/** Desired velocity for the direct (hover/flutter/settle) modes. */
	public double wantX, wantY, wantZ;
	/** Max velocity change per tick in the direct modes. */
	public double maxAccel = 0.02;

	// ---- result
	public double vx, vy, vz;

	public void fromVelocity(final double x, final double y, final double z) {
		double h = Math.sqrt(x * x + z * z);
		this.speed = Math.sqrt(h * h + y * y);
		if (h > 1.0E-4) {
			this.heading = Math.atan2(-x, z);
		}
		this.gamma = this.speed > 1.0E-4 ? Math.atan2(y, h) : 0.0;
		this.vx = x;
		this.vy = y;
		this.vz = z;
	}

	public void updateVelocity() {
		double c = Math.cos(this.gamma);
		this.vx = -Math.sin(this.heading) * c * this.speed;
		this.vy = Math.sin(this.gamma) * this.speed;
		this.vz = Math.cos(this.heading) * c * this.speed;
	}

	public double horizontalSpeed() {
		return Math.sqrt(this.vx * this.vx + this.vz * this.vz);
	}

	public void copyFrom(final FlightState o) {
		this.speed = o.speed;
		this.heading = o.heading;
		this.gamma = o.gamma;
		this.bank = o.bank;
		this.stamina = o.stamina;
		this.vx = o.vx;
		this.vy = o.vy;
		this.vz = o.vz;
	}
}
