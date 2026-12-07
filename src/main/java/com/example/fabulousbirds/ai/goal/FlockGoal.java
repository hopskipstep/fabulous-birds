package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentKind;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flock followers. While the leader flies, a follower steers by the three boids rules plus a pull toward
 * the leader:
 * <ul>
 *   <li>separation from the nearest neighbours,</li>
 *   <li>alignment with their velocity,</li>
 *   <li>cohesion toward their centre.</li>
 * </ul>
 * The result goes through the flight physics like any other intent, so the bird still turns and accelerates
 * like a bird.
 *
 * <p>When the leader takes off, followers launch 5–25 ticks later, so the group lifts off together. When the
 * leader lands, each follower picks its own spot nearby.
 */
public class FlockGoal extends BirdGoal {
	private enum Stage { FOLLOW, LAND }

	private Stage stage = Stage.FOLLOW;
	private boolean landingIssued;

	public FlockGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE));
	}

	private @Nullable Mob leader() {
		BirdBrain brain = this.brain();
		if (!this.cfg().behaviours.flocking || !brain.isFollower(this.bird)) {
			return null;
		}
		Mob leader = brain.flock.leader();
		return leader.isAlive() && leader.level() == this.bird.level() ? leader : null;
	}

	private static BirdFlightControl flightOf(final Mob p) {
		return ((FabulousBird) p).fabulousbirds$flight();
	}

	@Override
	protected boolean runsInSkyFlock() {
		return true;
	}

	@Override
	public boolean canUse() {
		if (this.blocked()) {
			return false;
		}
		Mob leader = this.leader();
		if (leader == null || flightOf(leader) == null) {
			return false;
		}
		BirdFlightControl mine = this.flight();
		BirdFlightControl theirs = flightOf(leader);
		long now = this.now();
		BirdBrain brain = this.brain();
		if (theirs.airborne()) {
			if (brain.leaderTookOffAt < now - 400 || brain.leaderTookOffAt == Long.MIN_VALUE / 2) {
				brain.leaderTookOffAt = now;
				brain.followDelay = this.randomBetween(5, 25);
			}
			// Group take-off: grounded followers launch a moment after the leader.
			return mine.airborne() || now - brain.leaderTookOffAt >= brain.followDelay;
		}
		brain.leaderTookOffAt = Long.MIN_VALUE / 2;
		// Leader down: airborne followers come in to land nearby, grounded ones far away fly over. Not a follower that
		// is just settling onto something (a little idle hop to the next post, the end of a landing): taking over
		// there sent it off on a flight to the leader instead of the hop it was making.
		boolean settling = mine.mode() == FlightMode.SETTLE;
		return mine.airborne() && !settling || this.bird.distanceToSqr(leader) > 12 * 12;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.stage = Stage.FOLLOW;
		this.landingIssued = false;
		if (Birds.resting(this.bird) && !Birds.orderedToSit(this.bird)) {
			Birds.setResting(this.bird, false);
		}
	}

	@Override
	public boolean canContinueToUse() {
		Mob leader = this.leader();
		if (leader == null || flightOf(leader) == null) {
			return false;
		}
		if (this.stage == Stage.LAND) {
			if (flightOf(leader).airborne() && !this.leaderLanding(leader)) {
				return true; // leader took off again: back to following
			}
			IntentStatus status = this.flight().status(this);
			return !this.landingIssued || status == IntentStatus.ACTIVE;
		}
		return true;
	}

	private boolean leaderLanding(final Mob leader) {
		BirdFlightControl f = flightOf(leader);
		return !f.airborne() || f.intentKind() == IntentKind.LAND_AT && leader.position().distanceToSqr(f.intentTarget()) < 8 * 8;
	}

	@Override
	public void tick() {
		Mob leader = this.leader();
		if (leader == null) {
			return;
		}
		boolean landing = this.leaderLanding(leader);
		if (!landing) {
			this.stage = Stage.FOLLOW;
			this.landingIssued = false;
			this.steer(leader);
			return;
		}
		if (this.stage == Stage.FOLLOW) {
			this.stage = Stage.LAND;
			this.landingIssued = false;
		}
		if (!this.landingIssued && this.bird.tickCount % 5 == 0) {
			BirdFlightControl lf = flightOf(leader);
			Vec3 near = lf.intentKind() == IntentKind.LAND_AT ? lf.intentTarget() : leader.position();
			if (Birds.profile(this.bird).swims() && com.example.fabulousbirds.world.Spots.waterSurface(this.bird.level(), near.x, near.z) != null) {
				// The leader is coming down on the water: join it there.
				Vec3 water = com.example.fabulousbirds.world.Spots.openWater(this.bird.level(), near, 4, this.bird.getRandom(), 8);
				if (water != null) {
					this.landingIssued = true;
					this.flight().landAt(this, water, Urgency.CALM);
					return;
				}
			}
			boolean leaderOnPerch = PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(net.minecraft.core.BlockPos.containing(near).below()));
			boolean leaderOnGround = PerchFinder.isForageGround(this.bird, this.bird.level().getBlockState(net.minecraft.core.BlockPos.containing(near).below()));
			PerchFinder.Kind kind = leaderOnPerch ? PerchFinder.Kind.PERCH : (leaderOnGround ? PerchFinder.Kind.GROUND : PerchFinder.Kind.ANY);
			PerchFinder.Perch spot = PerchFinder.find(this.bird, near, 5, 4, kind, near, false, this.data().perches);
			if (spot == null && kind != PerchFinder.Kind.ANY) {
				spot = PerchFinder.find(this.bird, near, 6, 5, PerchFinder.Kind.ANY, near, false, this.data().perches);
			}
			if (spot != null) {
				this.landingIssued = true;
				this.data().perches.claim(spot.block(), this.bird, this.now(), 400);
				this.brain().perch = spot.block();
				this.flight().landAt(this, spot.point(), Urgency.CALM);
			} else if (this.flight().airborne()) {
				this.steer(leader);
			}
		}
	}

	/** Boids: separation + alignment + cohesion + follow the leader. */
	private void steer(final Mob leader) {
		FabulousBirdsConfig.Flocking cfg = this.cfg().flocking;
		Vec3 pos = this.bird.position();
		Vec3 sep = Vec3.ZERO;
		Vec3 align = Vec3.ZERO;
		Vec3 centre = Vec3.ZERO;
		int n = 0;
		for (Mob other : this.brain().neighbours) {
			if (!other.isAlive() || other.level() != this.bird.level()) {
				continue;
			}
			Vec3 d = pos.subtract(other.position());
			double dist = d.length();
			if (dist < cfg.separation && dist > 1.0E-3) {
				sep = sep.add(d.scale(1.0 / (dist * dist)));
			}
			Vec3 v = velocity(other);
			align = align.add(v);
			centre = centre.add(other.position());
			n++;
		}
		BirdFlightControl lf = flightOf(leader);
		Vec3 leaderVel = velocity(leader);
		Vec3 goal = leader.position().add(leaderVel.scale(10)).subtract(pos);
		Vec3 dir = norm(goal).scale(cfg.wGoal);
		if (n > 0) {
			dir = dir.add(norm(align).scale(cfg.wAlignment));
			Vec3 coh = centre.scale(1.0 / n).subtract(pos);
			dir = dir.add(norm(coh).scale(cfg.wCohesion * Math.min(1.0, coh.length() / 6.0)));
		}
		dir = dir.add(sep.scale(cfg.wSeparation));
		// Match the leader's speed: a little faster when behind it, a little slower when ahead. (Taking the faster of
		// the neighbours' and the leader's speed made big flocks speed each other up, overshoot the leader and scatter.)
		double lag = leader.distanceTo(this.bird);
		Vec3 leaderDir = horizontal(leaderVel);
		boolean ahead = leaderDir.lengthSqr() > 1.0E-4 && horizontal(pos.subtract(leader.position())).dot(norm(leaderDir)) > 2.0;
		double speed = lf.state.speed + (ahead ? -0.04 : (lag > 8 ? 0.05 : (lag > 4 ? 0.02 : 0)));
		speed = Math.max(0.16, Math.min(0.42, speed));
		Vec3 desired = norm(dir).scale(speed);
		Urgency u = lag > 12 ? Urgency.URGENT : Urgency.NORMAL;
		BirdFlightControl mine = this.flight();
		if (!mine.airborne()) {
			mine.takeOff(pos.add(desired.scale(10)).add(0, 2, 0), Urgency.NORMAL);
		}
		mine.steer(this, desired, u);
	}

	private static Vec3 velocity(final Mob p) {
		BirdFlightControl f = flightOf(p);
		if (f != null && f.airborne()) {
			return new Vec3(f.state.vx, f.state.vy, f.state.vz);
		}
		return p.getDeltaMovement();
	}

	private static Vec3 norm(final Vec3 v) {
		double len = v.length();
		return len < 1.0E-6 ? Vec3.ZERO : v.scale(1.0 / len);
	}

}
