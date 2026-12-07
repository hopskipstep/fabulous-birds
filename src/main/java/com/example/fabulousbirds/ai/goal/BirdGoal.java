package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.world.BirdLevelData;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Shared plumbing for the bird goals: access to the flight controller, brain and level services. */
public abstract class BirdGoal extends Goal {
	protected final Mob bird;

	protected BirdGoal(final Mob bird, final EnumSet<Goal.Flag> flags) {
		this.bird = bird;
		this.setFlags(flags);
	}

	protected BirdFlightControl flight() {
		return ((FabulousBird) this.bird).fabulousbirds$flight();
	}

	protected BirdBrain brain() {
		return ((FabulousBird) this.bird).fabulousbirds$brain();
	}

	protected ServerLevel level() {
		return (ServerLevel) this.bird.level();
	}

	protected long now() {
		return this.bird.level().getGameTime();
	}

	protected BirdLevelData data() {
		return BirdLevelData.get(this.level());
	}

	protected FabulousBirdsConfig.Data cfg() {
		return FabulousBirdsConfig.get();
	}

	protected RoutineClock.Phase phase() {
		return RoutineClock.phase(this.bird.level(), this.brain());
	}

	/**
	 * Goals of ours never run on a gametest-harnessed bird, a passenger, or one without the flight control. Birds of
	 * a big sky flock only run the goals that keep them up there ({@link #runsInSkyFlock()}).
	 */
	protected boolean blocked() {
		return this.flight() == null || this.brain().testHarness || this.bird.isPassenger() || this.bird.isNoAi()
			|| this.brain().skyFlock && !this.runsInSkyFlock();
	}

	/** Whether this goal also runs for sky-flock birds (which never land). */
	protected boolean runsInSkyFlock() {
		return false;
	}

	/** Take over movement: stale vanilla navigation must not steer the bird any more. */
	protected void claimMovement() {
		this.bird.getNavigation().stop();
	}

	protected boolean airTrafficFull() {
		return this.data().flocks.airborneCount() >= this.cfg().performance.maxActiveFlightBirds;
	}

	protected boolean playerNearby() {
		return this.level().hasNearbyAlivePlayer(this.bird.getX(), this.bird.getY(), this.bird.getZ(), this.cfg().performance.lodPlayerDistance);
	}

	protected int randomBetween(final int min, final int max) {
		return min + this.bird.getRandom().nextInt(Math.max(1, max - min + 1));
	}

	/**
	 * Wild birds keep their distance from players: a walking player within ~3 blocks (5 sprinting, 1.5
	 * sneaking), scaled by the bird's boldness, startles the bird and its flock. Returns true if startled.
	 */
	protected boolean checkPlayerStartle() {
		if (Birds.isTame(this.bird) || !this.cfg().allBirds.shyOfPlayers || !this.every(10)) {
			return false;
		}
		Player player = this.level().getNearestPlayer(this.bird.getX(), this.bird.getY(), this.bird.getZ(), 6.0,
			e -> e instanceof Player p && !p.isSpectator() && !p.isCreative());
		if (player == null) {
			return false;
		}
		double range = player.isShiftKeyDown() ? 1.5 : (player.isSprinting() ? 5.0 : 3.0);
		range *= (1.2 - 0.6 * this.brain().boldness(this.bird.getRandom())) * Birds.profile(this.bird).startleScale();
		if (player.distanceToSqr(this.bird) < range * range) {
			BirdLevelData data = this.data();
			data.startles.startle(this.bird, player.position(), this.now(), data.flocks.birds());
			return true;
		}
		return false;
	}

	/** Wild birds: start or stop the quick-peck animation (drawn by the client). */
	protected void setPecking(final boolean pecking) {
		if (this.bird instanceof com.example.fabulousbirds.entity.WildBird wild) {
			wild.setPecking(pecking);
		}
	}

	/**
	 * True once every {@code ticks} ticks of this goal's ticking. Vanilla runs most goals only every other tick, on the
	 * ticks where {@code tickCount + id} is even, so a plain {@code tickCount % n} with an even {@code n} would never
	 * fire for half the birds.
	 */
	protected boolean every(final int ticks) {
		return (this.bird.tickCount + this.bird.getId()) % ticks == 0;
	}

	protected static Vec3 horizontal(final Vec3 v) {
		return new Vec3(v.x, 0, v.z);
	}

	@Override
	public void stop() {
		BirdFlightControl flight = this.flight();
		if (flight != null) {
			flight.clearIntent(this);
		}
	}
}
