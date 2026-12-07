package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * A gull's way of getting about its bit of shore (it replaces the songbird's "fly to another tree"): after a rest on
 * the beach or the water it either moves to a new spot nearby (the beach, a rock or post, open water), or patrols:
 * two to four legs along the shore and out over the water at 5–12 blocks, then down somewhere. It never strays more
 * than {@link Seagull#HOME_RANGE} blocks from where it belongs.
 */
public class ShoreFlightGoal extends BirdGoal {
	private final Seagull gull;
	private int legsLeft;
	private boolean landing;

	public ShoreFlightGoal(final Seagull gull) {
		super(gull, EnumSet.of(Goal.Flag.MOVE));
		this.gull = gull;
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || this.brain().isFollower(this.bird) || !this.flight().landed() || this.now() >= this.brain().idleCooldownUntil
			|| this.airTrafficFull() || this.phase() != RoutineClock.Phase.DAY) {
			return false;
		}
		return this.playerNearby() || this.bird.getRandom().nextInt(4) == 0;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.release(this.bird);
		this.landing = false;
		double r = this.bird.getRandom().nextDouble();
		boolean farFromHome = this.bird.position().distanceTo(this.gull.homeCentre()) > Seagull.HOME_RANGE * 0.6;
		if (r < 0.45 || farFromHome) {
			this.legsLeft = this.randomBetween(2, 4);
			this.nextLeg();
		} else {
			this.legsLeft = 0;
			this.landSomewhere(this.pointNear(this.bird.position(), 8, 20));
		}
	}

	/** A random point {@code min..max} blocks from {@code from}, pulled back toward home when that is too far out. */
	private Vec3 pointNear(final Vec3 from, final double min, final double max) {
		double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
		double d = min + this.bird.getRandom().nextDouble() * (max - min);
		Vec3 p = from.add(Math.cos(a) * d, 0, Math.sin(a) * d);
		Vec3 home = this.gull.homeCentre();
		Vec3 off = new Vec3(p.x - home.x, 0, p.z - home.z);
		double limit = Seagull.HOME_RANGE * 0.7;
		if (off.length() > limit) {
			p = home.add(off.normalize().scale(limit));
		}
		return p;
	}

	private void nextLeg() {
		Vec3 p = this.pointNear(this.bird.position(), 10, 26);
		int ground = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(p.x), (int) Math.floor(p.z));
		Vec3 to = new Vec3(p.x, ground + this.randomBetween(5, 12), p.z);
		this.flight().flyTo(this, to, Urgency.CALM);
	}

	/**
	 * Pick where to come down near {@code centre}. A post or a wall in reach wins most of the time, a rock often; else
	 * open water, the beach, or whatever perch there is. The lookout search covers every column out to 12 blocks (a
	 * lone fence post is easily missed by random sampling); it runs once per flight, so the extra cost is small.
	 */
	private void landSomewhere(final Vec3 centre) {
		this.landing = true;
		PerchFinder.Perch lookout = PerchFinder.find(this.bird, centre, 14, 16, PerchFinder.Kind.PERCH, centre, false, this.data().perches, 2);
		if (lookout != null) {
			BlockState state = this.level().getBlockState(lookout.block());
			double odds = PerchFinder.isPost(state) ? 0.85 : PerchFinder.isRock(state) ? 0.5 : 0;
			if (this.bird.getRandom().nextDouble() < odds) {
				this.data().perches.claim(lookout.block(), this.bird, this.now(), 600);
				this.brain().perch = lookout.block();
				this.flight().landAt(this, lookout.point(), Urgency.CALM);
				return;
			}
		}
		double r = this.bird.getRandom().nextDouble();
		Vec3 spot = null;
		if (r < 0.35) {
			spot = Spots.openWater(this.level(), centre, 14, this.bird.getRandom(), 12);
		}
		if (spot == null) {
			PerchFinder.Kind kind = r < 0.75 ? PerchFinder.Kind.GROUND : PerchFinder.Kind.PERCH;
			PerchFinder.Perch perch = PerchFinder.find(this.bird, centre, 14, 16, kind, centre, false, this.data().perches);
			if (perch == null && kind == PerchFinder.Kind.PERCH) {
				perch = PerchFinder.find(this.bird, centre, 14, 16, PerchFinder.Kind.GROUND, centre, false, this.data().perches);
			}
			if (perch != null) {
				this.data().perches.claim(perch.block(), this.bird, this.now(), 600);
				this.brain().perch = perch.block();
				spot = perch.point();
			}
		}
		if (spot == null) {
			spot = Spots.openWater(this.level(), centre, 20, this.bird.getRandom(), 16);
		}
		if (spot != null) {
			this.flight().landAt(this, spot, Urgency.CALM);
		} else {
			this.flight().clearIntent(this); // nothing found: the controller lands wherever it can
		}
	}

	@Override
	public void tick() {
		if (this.landing || this.flight().status(this) != IntentStatus.DONE) {
			return;
		}
		if (--this.legsLeft > 0) {
			this.nextLeg();
		} else {
			this.landSomewhere(this.bird.position());
		}
	}

	@Override
	public boolean canContinueToUse() {
		IntentStatus status = this.flight().status(this);
		return this.phase() == RoutineClock.Phase.DAY
			&& (status == IntentStatus.ACTIVE || !this.landing && status == IntentStatus.DONE);
	}
}
