package com.example.fabulousbirds.flight;

import com.example.fabulousbirds.FabulousBirdsConfig.Flight;

/**
 * One tick of bird flight as a point mass in coordinated flight. No Minecraft types, so it can be tested
 * deterministically.
 *
 * <ul>
 *   <li>Drag is parasitic {@code c_d·V²} plus induced {@code k_i/V²}. With the defaults the best glide is
 *       at V ≈ 0.22 b/t with L/D ≈ 6.</li>
 *   <li>Turning comes from banking: {@code ω = g·tan φ / V}. That makes turns tighter when slow and wider
 *       when fast, the way a real bird turns.</li>
 *   <li>Lift is limited by airspeed: the available load factor is {@code min(2, (V/V_stall)²)}. A slow bird
 *       cannot pull up or turn hard. It sinks and its nose drops, which is a stall.</li>
 *   <li>Flapping adds thrust and costs stamina.</li>
 * </ul>
 */
public final class FlightPhysics {
	private static final double MAX_GAMMA = Math.toRadians(70);
	private static final double MIN_GAMMA = Math.toRadians(-80);
	private static final double MAX_LOAD = 2.0;

	private FlightPhysics() {
	}

	public static double drag(final Flight p, final double v) {
		double vi = Math.max(v, 0.08);
		return p.parasiticDrag * v * v + p.inducedDrag / (vi * vi);
	}

	public static double loadAvailable(final Flight p, final double v) {
		double r = v / p.stallSpeed;
		return Math.min(MAX_LOAD, r * r);
	}

	/** Path angle of an unpowered glide at airspeed {@code v} (negative). */
	public static double glideAngle(final Flight p, final double v) {
		return -Math.asin(Math.min(1.0, drag(p, v) / p.gravity));
	}

	/**
	 * Acceleration per unit of flap thrust. Flapping is power-limited (thrust ~ power / airspeed), so a slow bird
	 * gets more thrust from the same effort: up to 1.8x below cruise speed, which is what makes a steep take-off
	 * climb possible.
	 */
	public static double thrustAccel(final Flight p, final double v) {
		return p.flapAccel * clamp(0.22 / Math.max(v, 0.05), 1.0, 1.8);
	}

	/** Thrust (in flap units) needed to fly at {@code v} along path angle {@code gamma}. */
	public static double thrustFor(final Flight p, final double v, final double gamma) {
		return (drag(p, v) + p.gravity * Math.sin(gamma)) / thrustAccel(p, v);
	}

	public static double turnRadius(final Flight p, final double v, final double bank) {
		return v * v / (p.gravity * Math.tan(Math.max(bank, 0.05)));
	}

	public static double wrap(final double angle) {
		double a = angle % (Math.PI * 2);
		if (a >= Math.PI) {
			a -= Math.PI * 2;
		} else if (a < -Math.PI) {
			a += Math.PI * 2;
		}
		return a;
	}

	public static double clamp(final double v, final double min, final double max) {
		return v < min ? min : (v > max ? max : v);
	}

	/**
	 * Aerodynamic step: applies the command in {@code s} (bank, path angle, thrust, drag multiplier, lift) and
	 * writes the new speed, heading, path angle and velocity.
	 *
	 * @param maxBank bank limit for this tick, radians
	 */
	public static void step(final FlightState s, final Flight p, final double maxBank) {
		final double g = p.gravity;

		// Roll toward the commanded bank at a limited roll rate.
		double roll = Math.toRadians(p.rollRateDeg);
		double bankCmd = clamp(s.bankCmd, -maxBank, maxBank);
		s.bank += clamp(bankCmd - s.bank, -roll, roll);

		double v = s.speed;
		double vEff = Math.max(v, 0.05);
		double cosG = Math.cos(s.gamma);

		// Speed: thrust minus drag minus the gravity component along the path.
		double d = drag(p, v) * s.dragMul;
		double dV = s.thrust * thrustAccel(p, v) - d - g * Math.sin(s.gamma);

		// Turn rate and pitch rate want; then cap the total lift at what the airspeed can deliver.
		double omega = g * Math.tan(s.bank) / vEff;
		double maxRate = Math.toRadians(p.maxPitchRateDeg);
		double gammaRate = clamp((s.gammaCmd - s.gamma) * 0.3, -maxRate, maxRate);
		double aLat = vEff * omega * cosG;
		double aVert = vEff * gammaRate + g * cosG;
		double liftMax = loadAvailable(p, v) * g;
		double liftNeed = Math.hypot(aVert, aLat);
		if (liftNeed > liftMax) {
			double k = liftMax / liftNeed;
			aVert *= k;
			aLat *= k;
			// The nose may drop faster than the normal pitch rate when the wing cannot carry the bird.
			gammaRate = Math.max((aVert - g * cosG) / vEff, -3 * maxRate);
			omega = aLat / (vEff * Math.max(cosG, 0.2));
		}

		s.gamma = clamp(s.gamma + gammaRate, MIN_GAMMA, MAX_GAMMA);
		s.heading = wrap(s.heading + omega);
		s.speed = clamp(v + dV, 0.0, p.maxSpeed);
		s.updateVelocity();
		s.vy += s.lift;

		// Stamina: flapping costs roughly with power^1.5, unpowered flight slowly recovers.
		if (s.thrust > 0.01) {
			s.stamina -= p.staminaFlapCost * Math.pow(s.thrust, 1.5);
		} else {
			s.stamina += p.staminaRegenGlide;
		}
		s.stamina = clamp(s.stamina, 0.0, 1.0);
	}

	/**
	 * Direct step for hovering, fluttering and settling: the velocity moves toward the wanted velocity by at
	 * most {@code maxAccel} (gravity is held by the wings).
	 *
	 * @param staminaCost stamina used this tick
	 */
	public static void stepDirect(final FlightState s, final double staminaCost) {
		double dx = s.wantX - s.vx;
		double dy = s.wantY - s.vy;
		double dz = s.wantZ - s.vz;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len > s.maxAccel) {
			double k = s.maxAccel / len;
			dx *= k;
			dy *= k;
			dz *= k;
		}
		double bank = s.bank;
		s.fromVelocity(s.vx + dx, s.vy + dy, s.vz + dz);
		s.bank = bank * 0.8; // level the wings
		s.stamina = clamp(s.stamina - staminaCost, 0.0, 1.0);
	}
}
