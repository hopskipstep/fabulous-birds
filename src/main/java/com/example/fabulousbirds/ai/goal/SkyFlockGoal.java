package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import java.util.EnumSet;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The leader of a big sky flock: roams in long legs between points high above the ground (the sky-flight altitude),
 * all around the spot where the flock appeared, and never comes down. The route is shared by the whole flock. The rest of the flock follows it (flock goal);
 * none of them tire (see the flight control). They stay up there until they despawn.
 */
public class SkyFlockGoal extends BirdGoal {
	private static final long LEG_TICKS = 400;

	public SkyFlockGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
	}

	@Override
	protected boolean runsInSkyFlock() {
		return true;
	}

	@Override
	public boolean canUse() {
		return !this.blocked() && this.brain().skyFlock && !this.brain().isFollower(this.bird);
	}

	@Override
	public boolean canContinueToUse() {
		return this.canUse();
	}

	@Override
	public void start() {
		this.claimMovement();
		if (this.brain().skyAnchor == null) {
			this.brain().skyAnchor = this.bird.position();
		}
		this.nextLeg();
	}

	@Override
	public void tick() {
		BirdFlightControl flight = this.flight();
		Vec3 target = this.waypoint(this.leg());
		if (horizontal(target.subtract(this.bird.position())).length() < 10) {
			target = this.waypoint(this.leg() + 1); // already there: carry on to the next one
		}
		if (flight.status(this) != IntentStatus.ACTIVE || flight.intentTarget().distanceToSqr(target) > 4) {
			if (flight.landed()) {
				flight.takeOff(target, Urgency.NORMAL); // somehow came down: straight back up
			}
			flight.flyTo(this, target, Urgency.CALM);
		}
	}

	private void nextLeg() {
		this.tick();
	}

	/** Which leg of the route the flock is on (a new one every 20 seconds). */
	private long leg() {
		return this.now() / LEG_TICKS;
	}

	/**
	 * The flock's route: waypoints derived from where the flock appeared and the leg number, so every bird that ends
	 * up leading a part of the flock (when it splits up) flies to the same points and the parts find each other again.
	 */
	private Vec3 waypoint(final long leg) {
		Vec3 anchor = this.brain().skyAnchor;
		FabulousBirdsConfig.SkyFlights cfg = this.cfg().skyFlights;
		long seed = Double.doubleToLongBits(anchor.x) * 31 + Double.doubleToLongBits(anchor.z) * 17 + leg * 0x9E3779B97F4A7C15L;
		java.util.Random random = new java.util.Random(seed);
		double radius = Math.max(48, cfg.roamRadius);
		double a = random.nextDouble() * Math.PI * 2;
		double d = radius * (0.3 + 0.7 * random.nextDouble());
		double x = anchor.x + Math.cos(a) * d;
		double z = anchor.z + Math.sin(a) * d;
		int altitude = cfg.minAltitude + random.nextInt(Math.max(1, cfg.maxAltitude - cfg.minAltitude + 1));
		int ground = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
		return new Vec3(x, Math.min(ground + altitude, this.level().getMaxY() - 8), z);
	}
}
