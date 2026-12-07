package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Now and then on a fine day, catch a thermal: circle up in wide loops to 8–20 blocks above the canopy
 * (gliding, the rising air does the work), then glide down to a perch somewhere within gliding range. A
 * flock comes along because its followers track the leader.
 */
public class SoarGoal extends BirdGoal {
	private boolean descending;
	private long until;

	public SoarGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().behaviours.soaring || !Birds.profile(this.bird).soars() || Birds.isTame(this.bird) || this.brain().isFollower(this.bird)) {
			return false;
		}
		if (this.now() < this.brain().nextSoarCheck) {
			return false;
		}
		this.brain().nextSoarCheck = this.now() + 20;
		BirdFlightControl flight = this.flight();
		Object owner = flight.intentOwner();
		// Landed: only in the window after a rest. Otherwise only really in the air (not while just touching down).
		boolean free = flight.landed() ? this.now() < this.brain().idleCooldownUntil
			: flight.airborne() && (owner == null || owner == BirdFlightControl.AUTO);
		if (!free || this.phase() != RoutineClock.Phase.DAY || this.level().isRaining() || flight.stamina() < 0.6 || this.airTrafficFull()) {
			return false;
		}
		// Checked about three times in the window after each perch session (roughly one session a minute), so the
		// per-check chance is a third of the configured per-minute chance.
		if (this.bird.getRandom().nextDouble() >= this.cfg().soaring.chancePerMinute / 3.0) {
			return false;
		}
		return this.playerNearby() && this.level().canSeeSky(this.bird.blockPosition().above(2));
	}

	@Override
	public void start() {
		this.claimMovement();
		this.descending = false;
		this.until = this.now() + 1600;
		this.data().perches.release(this.bird);
		Vec3 pos = this.bird.position();
		Vec3 centre = pos.add((this.bird.getRandom().nextDouble() - 0.5) * 6, 0, (this.bird.getRandom().nextDouble() - 0.5) * 6);
		int canopy = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(centre.x), (int) Math.floor(centre.z));
		double top = Math.max(pos.y, canopy) + this.randomBetween(this.cfg().soaring.minAltitude, this.cfg().soaring.maxAltitude);
		double radius = this.cfg().soaring.radiusMin + this.bird.getRandom().nextDouble() * (this.cfg().soaring.radiusMax - this.cfg().soaring.radiusMin);
		this.flight().takeOff(centre.add(0, 4, 0), Urgency.NORMAL);
		this.flight().orbit(this, centre, radius, this.bird.getRandom().nextBoolean(), true, top);
	}

	@Override
	public void tick() {
		if (!this.descending && this.flight().status(this) == IntentStatus.DONE) {
			this.descending = true;
			// Glide range from this height: about altitude * L/D, with a margin.
			Vec3 pos = this.bird.position();
			int ground = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(pos.x), (int) Math.floor(pos.z));
			int range = (int) Math.min(32, Math.max(8, (pos.y - ground) * 6 * 0.6));
			PerchFinder.Perch perch = PerchFinder.find(this.bird, pos, range, (int) (pos.y - ground) + 4, PerchFinder.Kind.PERCH, pos, false,
				this.data().perches);
			if (perch != null) {
				this.data().perches.claim(perch.block(), this.bird, this.now(), 800);
				this.brain().perch = perch.block();
				this.flight().landAt(this, perch.point(), Urgency.CALM);
			} else {
				this.flight().clearIntent(this); // the controller auto-lands
			}
		}
	}

	@Override
	public boolean canContinueToUse() {
		return this.now() < this.until && this.flight().status(this) == IntentStatus.ACTIVE && this.phase() == RoutineClock.Phase.DAY
			|| !this.descending && this.flight().status(this) == IntentStatus.DONE;
	}
}
