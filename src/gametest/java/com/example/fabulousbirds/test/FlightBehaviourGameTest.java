package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.abs;
import static com.example.fabulousbirds.test.BirdTestRig.bird;
import static com.example.fabulousbirds.test.BirdTestRig.flight;
import static com.example.fabulousbirds.test.BirdTestRig.heading;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Flight in a real world: the controller plus physics plus collisions. Birds fly in the open sky above the
 * test structure (large padding), driven by intents with every goal removed.
 */
public class FlightBehaviourGameTest {
	private static final double DEG = Math.PI / 180;

	/** Turn rate per tick never exceeds what bank + airspeed allow; yaw never snaps. */
	@GameTest(maxTicks = 260, padding = 48, skyAccess = true)
	public void turnRateBounded(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot parrot = bird(helper, 4, 30, 4);
			BirdFlightControl f = flight(parrot);
			f.forceState(FlightMode.FLAP, 0.26, 0, 0);
			f.orbit(TEST, abs(helper, 10, 30, 4), 5, true, false, 0);
			double g = FabulousBirdsConfig.get().flight.gravity;
			double[] last = {Double.NaN, parrot.getYRot()};
			int[] tick = {0};
			helper.onEachTick(() -> {
				tick[0]++;
				if (f.mode().direct() || !f.airborne()) {
					last[0] = Double.NaN;
					return;
				}
				double h = f.state.heading;
				if (!Double.isNaN(last[0])) {
					double dPsi = Math.abs(com.example.fabulousbirds.flight.FlightPhysics.wrap(h - last[0]));
					double bound = g * Math.tan(60 * DEG) / Math.max(f.state.speed, 0.05) + 0.01;
					helper.assertTrue(dPsi <= bound, "turn rate " + Math.toDegrees(dPsi) + " deg/t exceeds " + Math.toDegrees(bound));
					double dYaw = Math.abs(net.minecraft.util.Mth.wrapDegrees(parrot.getYRot() - last[1]));
					helper.assertTrue(dYaw < 25, "yaw snapped by " + dYaw + " deg");
				}
				last[0] = h;
				last[1] = parrot.getYRot();
			});
			helper.runAfterDelay(240, () -> {
				helper.assertTrue(f.airborne(), "bird should still be flying, mode " + f.mode());
				parrot.discard();
				helper.succeed();
			});
		});
	}

	/** Vertical speed changes smoothly: no hover-style instant up/down reversal. */
	@GameTest(maxTicks = 320, padding = 48, skyAccess = true)
	public void noInstantVerticalReversal(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot parrot = bird(helper, 4, 30, 4);
			BirdFlightControl f = flight(parrot);
			f.forceState(FlightMode.FLAP, 0.26, 0, 0);
			Vec3 up = abs(helper, 4, 36, 18);
			Vec3 down = abs(helper, 4, 26, -10);
			double[] lastVy = {Double.NaN};
			helper.onEachTick(() -> {
				long t = helper.getTick();
				f.flyTo(TEST, (t / 60) % 2 == 0 ? up : down, Urgency.NORMAL);
				double vy = parrot.getDeltaMovement().y;
				if (!Double.isNaN(lastVy[0]) && !parrot.verticalCollision && !f.mode().direct() && f.mode() != FlightMode.STUMBLE) {
					helper.assertTrue(Math.abs(vy - lastVy[0]) <= 0.065, "vertical speed jumped from " + lastVy[0] + " to " + vy + " in one tick");
				}
				lastVy[0] = vy;
			});
			helper.runAfterDelay(300, () -> {
				parrot.discard();
				helper.succeed();
			});
		});
	}

	/** A long shallow descent is flown as an unpowered glide, not by flapping or hovering down. */
	@GameTest(maxTicks = 200, padding = 48, skyAccess = true)
	public void descentIsUnpowered(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot parrot = bird(helper, 4, 34, -16);
			BirdFlightControl f = flight(parrot);
			Vec3 start = parrot.position();
			Vec3 target = abs(helper, 4, 22, 24);
			f.forceState(FlightMode.GLIDE, 0.22, heading(start, target), -10 * DEG);
			f.flyTo(TEST, target, Urgency.CALM);
			int[] flapping = {0};
			int[] ticks = {0};
			helper.onEachTick(() -> {
				ticks[0]++;
				if (ticks[0] > 10 && f.mode().flapping()) {
					flapping[0]++;
				}
			});
			helper.runAfterDelay(120, () -> {
				double lost = start.y - parrot.getY();
				helper.assertTrue(lost > 3, "bird should have descended, lost only " + lost);
				helper.assertTrue(flapping[0] <= 5, "descent should be gliding, flapped " + flapping[0] + " ticks");
				helper.assertTrue(f.state.speed < 0.4, "glide should be speed-limited (air brake), V=" + f.state.speed);
				parrot.discard();
				helper.succeed();
			});
		});
	}

	/** Released almost motionless in the air: nose down, regain flying speed, lose only a few blocks. */
	@GameTest(maxTicks = 80, padding = 48, skyAccess = true)
	public void stallRecovery(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot parrot = bird(helper, 4, 30, 4);
			BirdFlightControl f = flight(parrot);
			f.forceState(FlightMode.FLAP, 0.03, 0, 0);
			f.flyTo(TEST, abs(helper, 4, 30, 30), Urgency.NORMAL);
			double startY = parrot.getY();
			helper.runAfterDelay(40, () -> {
				helper.assertTrue(f.state.speed >= FabulousBirdsConfig.get().flight.stallSpeed,
					"should have recovered flying speed, V=" + f.state.speed + " mode " + f.mode());
				double lost = startY - parrot.getY();
				helper.assertTrue(lost <= 4.0, "stall recovery lost " + lost + " blocks");
				parrot.discard();
				helper.succeed();
			});
		});
	}

	/** Taking off from the ground is a steep, powered climb. */
	@GameTest(maxTicks = 80, padding = 48, skyAccess = true)
	public void takeoffClimb(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 8);
			Parrot parrot = bird(helper, 4, 13, 4);
			BirdFlightControl f = flight(parrot);
			double[] startY = {Double.NaN};
			helper.runAfterDelay(5, () -> {
				startY[0] = parrot.getY();
				f.flyTo(TEST, abs(helper, 4, 24, 30), Urgency.NORMAL);
			});
			helper.runAfterDelay(26, () -> {
				double gained = parrot.getY() - startY[0];
				helper.assertTrue(gained >= 2.5, "take-off should climb at least 2.5 blocks in 20 ticks, climbed " + gained);
				helper.assertTrue(f.airborne(), "bird should be airborne, mode " + f.mode());
				parrot.discard();
				helper.succeed();
			});
		});
	}

	/** Cross-country flight keeps moving: almost no time is spent nearly motionless (hovering). */
	@GameTest(maxTicks = 300, padding = 48, skyAccess = true)
	public void cruiseNotHover(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot parrot = bird(helper, 4, 30, -12);
			BirdFlightControl f = flight(parrot);
			Vec3 target = abs(helper, 4, 31, 20);
			f.forceState(FlightMode.FLAP, 0.24, heading(parrot.position(), target), 0);
			f.flyTo(TEST, target, Urgency.NORMAL);
			int[] slow = {0};
			int[] airborne = {0};
			helper.onEachTick(() -> {
				if (f.airborne()) {
					airborne[0]++;
					if (parrot.getDeltaMovement().horizontalDistance() < 0.08 && parrot.position().distanceTo(target) > 1.5) {
						slow[0]++;
					}
				}
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE, "should reach the target, now " + parrot.position().distanceTo(target));
				helper.assertTrue(slow[0] <= airborne[0] * 0.05, "hover-like slow ticks: " + slow[0] + " of " + airborne[0]);
				parrot.discard();
			});
		});
	}

	/** Vanilla-style navigation.moveTo still gets the bird there (turn-radius-aware path following). */
	@GameTest(maxTicks = 300, padding = 48, skyAccess = true)
	public void vanillaNavigationAdapter(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot parrot = bird(helper, 4, 25, 4);
			BirdFlightControl f = flight(parrot);
			f.forceState(FlightMode.FLAP, 0.22, 0, 0);
			Vec3 target = abs(helper, 18, 28, 14);
			helper.onEachTick(() -> {
				if (parrot.getNavigation().isDone() && parrot.position().distanceTo(target) > 2.5) {
					parrot.getNavigation().moveTo(target.x, target.y, target.z, 1.0);
				}
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(parrot.position().distanceTo(target) < 2.5, "distance " + parrot.position().distanceTo(target));
				parrot.discard();
			});
		});
	}

	/** Lands precisely on a fence post, after slowing down in a flare. */
	@GameTest(maxTicks = 400, padding = 48, skyAccess = true)
	public void landsOnFence(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 8);
			helper.setBlock(4, 13, 4, Blocks.OAK_FENCE);
			helper.setBlock(4, 14, 4, Blocks.OAK_FENCE);
			Parrot parrot = bird(helper, 4, 22, -12);
			BirdFlightControl f = flight(parrot);
			BlockPos post = helper.absolutePos(new BlockPos(4, 14, 4));
			Vec3 spot = new Vec3(post.getX() + 0.5, post.getY() + 1.0, post.getZ() + 0.5);
			f.forceState(FlightMode.FLAP, 0.24, 0, 0);
			f.landAt(TEST, spot, Urgency.NORMAL);
			double[] speeds = new double[8];
			int[] n = {0};
			boolean[] wasAirborne = {true};
			double[] contactSpeed = {-1};
			helper.onEachTick(() -> {
				if (f.airborne()) {
					speeds[n[0]++ % 8] = f.state.speed;
					wasAirborne[0] = true;
				} else if (wasAirborne[0]) {
					wasAirborne[0] = false;
					contactSpeed[0] = speeds[(n[0] + 7) % 8];
				}
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE, "landing not done: " + f.describe());
				helper.assertTrue(parrot.onGround(), "should be standing");
				helper.assertTrue(helper.getLevel().getBlockState(parrot.blockPosition().below()).is(Blocks.OAK_FENCE)
					|| helper.getLevel().getBlockState(parrot.blockPosition()).is(Blocks.OAK_FENCE), "should stand on the fence, at " + parrot.position());
				helper.assertTrue(contactSpeed[0] >= 0 && contactSpeed[0] <= 0.13, "touchdown should be slow (flared), was " + contactSpeed[0]);
				parrot.discard();
			});
		});
	}

	/** With the master switch off, newly created parrots are fully vanilla. */
	@GameTest
	public void configDisabledIsVanilla(final GameTestHelper helper) {
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		cfg.enabled = false;
		Parrot parrot;
		try {
			parrot = helper.spawn(EntityTypes.PARROT, new Vec3(4, 2, 4));
		} finally {
			cfg.enabled = true;
		}
		helper.assertTrue(parrot.getMoveControl() instanceof FlyingMoveControl, "move control should be vanilla");
		helper.assertTrue(((com.example.fabulousbirds.FabulousBird) parrot).fabulousbirds$flight() == null, "no flight control");
		parrot.discard();
		helper.succeed();
	}
}
