package com.example.fabulousbirds.test;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBirdsConfig.Flight;
import com.example.fabulousbirds.flight.FlightPhysics;
import com.example.fabulousbirds.flight.FlightState;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/**
 * Pure flight-model checks: no world needed, each test integrates {@link FlightPhysics} in a loop and
 * succeeds at once. They pin down the shape of the default tuning (glide ratio, top speed, climb, stall,
 * stamina, turn radius), so a constant change that breaks the "feel" fails here first.
 */
public class FlightPhysicsGameTest {
	private static final double DEG = Math.PI / 180;

	private static Flight p() {
		return FabulousBirdsConfig.get().flight;
	}

	@GameTest
	public void glideRatioAboutSix(final GameTestHelper helper) {
		Flight p = p();
		double ld = 1.0 / Math.tan(-FlightPhysics.glideAngle(p, 0.22));
		helper.assertTrue(ld > 5.0 && ld < 7.0, "L/D at best glide should be 5..7 but is " + ld);

		FlightState s = state(0.22, FlightPhysics.glideAngle(p, 0.22));
		double x = 0;
		double y = 0;
		for (int i = 0; i < 200; i++) {
			s.thrust = 0;
			s.bankCmd = 0;
			s.gammaCmd = FlightPhysics.glideAngle(p, 0.22) + 2.0 * (s.speed - 0.22);
			FlightPhysics.step(s, p, 45 * DEG);
			x += s.horizontalSpeed();
			y += s.vy;
		}
		double ratio = x / -y;
		helper.assertTrue(ratio > 5.0 && ratio < 7.0, "integrated glide ratio should be 5..7 but is " + ratio);
		helper.assertTrue(Math.abs(s.speed - 0.22) < 0.03, "glide speed should hold near 0.22 but is " + s.speed);
		helper.succeed();
	}

	@GameTest
	public void maxLevelSpeed(final GameTestHelper helper) {
		Flight p = p();
		FlightState s = state(0.2, 0);
		for (int i = 0; i < 800; i++) {
			s.thrust = 1.0;
			s.gammaCmd = 0;
			s.bankCmd = 0;
			FlightPhysics.step(s, p, 45 * DEG);
		}
		helper.assertTrue(s.speed > 0.38 && s.speed < 0.44, "full-power level speed should be ~0.4 but is " + s.speed);
		helper.succeed();
	}

	@GameTest
	public void burstClimbIsSteep(final GameTestHelper helper) {
		Flight p = p();
		FlightState s = state(0.16, 0);
		double gammaMax = 0;
		for (int i = 0; i < 20; i++) {
			s.thrust = p.burstMultiplier;
			s.gammaCmd = 50 * DEG;
			s.bankCmd = 0;
			FlightPhysics.step(s, p, 45 * DEG);
			gammaMax = Math.max(gammaMax, s.gamma);
		}
		helper.assertTrue(gammaMax >= 40 * DEG, "burst climb should reach >= 40 deg but reached " + Math.toDegrees(gammaMax));
		helper.assertTrue(s.speed > 0.1, "burst climb should keep flying speed, has " + s.speed);
		helper.succeed();
	}

	@GameTest
	public void slowSteepTurnStallsAndSinks(final GameTestHelper helper) {
		Flight p = p();
		FlightState s = state(0.08, 0);
		s.bank = 60 * DEG;
		for (int i = 0; i < 5; i++) {
			s.thrust = 0;
			s.gammaCmd = 0;
			s.bankCmd = 60 * DEG;
			FlightPhysics.step(s, p, 60 * DEG);
		}
		helper.assertTrue(s.gamma < -10 * DEG, "a slow, steeply banked bird should sink, gamma=" + Math.toDegrees(s.gamma));
		helper.succeed();
	}

	@GameTest
	public void burstDrainsStamina(final GameTestHelper helper) {
		Flight p = p();
		FlightState s = state(0.3, 0);
		int ticks = 0;
		while (s.stamina > 0.2 && ticks < 1000) {
			s.thrust = p.burstMultiplier;
			s.gammaCmd = 0;
			s.bankCmd = 0;
			FlightPhysics.step(s, p, 45 * DEG);
			ticks++;
		}
		helper.assertTrue(ticks > 100 && ticks < 170, "burst flapping should tire the bird in 100..170 ticks but took " + ticks);
		helper.succeed();
	}

	@GameTest
	public void cruiseTurnRadius(final GameTestHelper helper) {
		Flight p = p();
		FlightState s = state(0.26, 0);
		s.bank = 45 * DEG;
		double startHeading = s.heading;
		double path = 0;
		int ticks = 0;
		double turned = 0;
		while (turned < Math.PI * 2 && ticks < 400) {
			s.bankCmd = 45 * DEG;
			s.gammaCmd = 0;
			s.thrust = FlightPhysics.thrustFor(p, s.speed, 0) + (0.26 - s.speed) * 20;
			double before = s.heading;
			FlightPhysics.step(s, p, 45 * DEG);
			turned += Math.abs(FlightPhysics.wrap(s.heading - before));
			path += s.horizontalSpeed();
			ticks++;
		}
		double radius = path / (Math.PI * 2);
		helper.assertTrue(radius > 2.3 && radius < 3.3, "45 deg turn at cruise should have a ~2.8 block radius but has " + radius);
		helper.assertTrue(Math.abs(FlightPhysics.wrap(s.heading - startHeading)) < 0.2, "full circle should return to the start heading");
		helper.succeed();
	}

	static FlightState state(final double speed, final double gamma) {
		FlightState s = new FlightState();
		s.speed = speed;
		s.gamma = gamma;
		s.heading = 0;
		s.updateVelocity();
		return s;
	}
}
