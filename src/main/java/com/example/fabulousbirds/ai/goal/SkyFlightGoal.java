package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.EnumSet;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Now and then a flock leader goes up high. It climbs in wide circles to 40–56 blocks above the ground, flies
 * a few legs at that height, then glides down to land, on the ground (foraging) or on a perch. The flock follows
 * through FlockGoal.
 *
 * <p>Cheap by design: one heightmap lookup per leg, and nothing per tick beyond the normal flight.
 */
public class SkyFlightGoal extends BirdGoal {
	private enum Stage { CLIMB, ROAM, DESCEND }

	private Stage stage = Stage.CLIMB;
	private Vec3 home = Vec3.ZERO;
	private int altitude;
	private int legs;
	private long until;

	public SkyFlightGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().behaviours.skyFlights || !Birds.profile(this.bird).skyFlights() || Birds.isTame(this.bird)
			|| this.brain().isFollower(this.bird) || this.now() < this.brain().nextSoarCheck) {
			return false;
		}
		this.brain().nextSoarCheck = this.now() + 20;
		BirdFlightControl flight = this.flight();
		Object owner = flight.intentOwner();
		boolean free = flight.landed() ? this.now() < this.brain().idleCooldownUntil : (owner == null || owner == BirdFlightControl.AUTO);
		if (!free || this.phase() != RoutineClock.Phase.DAY || this.level().isRaining() || flight.stamina() < 0.6 || this.airTrafficFull()) {
			return false;
		}
		// About three checks per window after a perch session.
		if (this.bird.getRandom().nextDouble() >= this.cfg().skyFlights.chance / 3.0) {
			return false;
		}
		// Not from inside a cave or under a roof (leaves overhead are fine).
		int open = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, this.bird.getBlockX(), this.bird.getBlockZ());
		return this.playerNearby() && this.bird.getY() >= open - 1;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.release(this.bird);
		FabulousBirdsConfig.SkyFlights cfg = this.cfg().skyFlights;
		this.stage = Stage.CLIMB;
		this.home = this.bird.position();
		this.altitude = this.randomBetween(cfg.minAltitude, cfg.maxAltitude);
		this.legs = this.randomBetween(2, 4);
		this.until = this.now() + 2400; // about two minutes in all; the way down starts by 1800
		double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
		Vec3 centre = this.home.add(Math.cos(a) * 6, 0, Math.sin(a) * 6);
		double top = Math.min(this.groundAt(centre) + this.altitude, this.level().getMaxY() - 8);
		this.flight().takeOff(centre.add(0, 4, 0), Urgency.NORMAL);
		this.flight().climbOrbit(this, centre, 9 + this.bird.getRandom().nextInt(5), this.bird.getRandom().nextBoolean(), top);
	}

	private int groundAt(final Vec3 at) {
		return this.level().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(at.x), (int) Math.floor(at.z));
	}

	@Override
	public void tick() {
		BirdFlightControl flight = this.flight();
		IntentStatus status = flight.status(this);
		if (this.stage != Stage.DESCEND && (flight.tired() || this.now() > this.until - 600)) {
			this.descend(); // tired or out of time: come down now
			return;
		}
		if (status != IntentStatus.DONE && status != IntentStatus.FAILED) {
			return;
		}
		if (this.stage == Stage.CLIMB || this.stage == Stage.ROAM) {
			if (this.legs-- > 0) {
				this.stage = Stage.ROAM;
				int radius = this.cfg().skyFlights.roamRadius;
				double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
				double d = radius * (0.4 + 0.6 * this.bird.getRandom().nextDouble());
				Vec3 at = this.home.add(Math.cos(a) * d, 0, Math.sin(a) * d);
				double y = Math.min(this.groundAt(at) + this.altitude, this.level().getMaxY() - 8);
				flight.flyTo(this, new Vec3(at.x, y, at.z), Urgency.NORMAL);
			} else {
				this.descend();
			}
		}
	}

	/** Glide down to the ground (to forage) or a perch below. */
	private void descend() {
		this.stage = Stage.DESCEND;
		Vec3 pos = this.bird.position();
		Vec3 below = new Vec3(pos.x, this.groundAt(pos), pos.z);
		boolean ground = this.bird.getRandom().nextDouble() < Math.max(0.3, Birds.profile(this.bird).groundPreference());
		PerchFinder.Perch spot = PerchFinder.find(this.bird, below, 16, 20, ground ? PerchFinder.Kind.GROUND : PerchFinder.Kind.PERCH, below,
			false, this.data().perches);
		if (spot == null) {
			spot = PerchFinder.find(this.bird, below, 16, 20, PerchFinder.Kind.ANY, below, false, this.data().perches);
		}
		if (spot != null) {
			this.data().perches.claim(spot.block(), this.bird, this.now(), 1200);
			this.flight().landAt(this, spot.point(), Urgency.CALM);
		} else {
			this.flight().clearIntent(this); // the controller glides down and lands on its own
		}
	}

	@Override
	public boolean canContinueToUse() {
		if (this.now() > this.until || this.phase() != RoutineClock.Phase.DAY && this.stage != Stage.DESCEND) {
			return false;
		}
		IntentStatus status = this.flight().status(this);
		return status == IntentStatus.ACTIVE || this.stage != Stage.DESCEND && status != IntentStatus.IDLE;
	}

	@Override
	public void stop() {
		super.stop();
		// Come all the way down and rest before the next one (a bird gliding down on its own counts as "free").
		this.brain().nextSoarCheck = this.now() + 1200;
	}
}
