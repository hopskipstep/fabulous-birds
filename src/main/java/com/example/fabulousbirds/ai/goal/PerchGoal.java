package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.ObstacleSensor;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * An airborne bird with nothing else to do picks a perch ahead of it (leaves, logs, fences, walls) and lands
 * there. It stakes a claim so other birds pick a different post. This replaces the controller's plain
 * auto-landing whenever a perch is in reach.
 */
public class PerchGoal extends BirdGoal {
	private PerchFinder.Perch perch;

	public PerchGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().behaviours.perching || this.brain().isFollower(this.bird)) {
			return false;
		}
		BirdFlightControl flight = this.flight();
		Object intentOwner = flight.intentOwner();
		boolean idleInAir = flight.airborne() && (intentOwner == null || intentOwner == BirdFlightControl.AUTO);
		if (!idleInAir || this.now() < this.brain().nextPerchSearch) {
			return false;
		}
		this.brain().nextPerchSearch = this.now() + 20 + (this.bird.getId() % 5);
		Vec3 centre;
		int radius = this.cfg().perching.searchRadius;
		LivingEntity owner = Birds.owner(this.bird);
		if (Birds.isTame(this.bird) && owner != null && owner.level() == this.bird.level()) {
			centre = owner.position();
			radius = 8;
		} else {
			centre = this.bird.position().add(ObstacleSensor.dir(flight.state.heading, 0).scale(radius * 0.5));
		}
		// Gulls look at every column out to 12 blocks: the posts and rocks they like are single blocks, easily missed by
		// random samples.
		int effort = Birds.profile(this.bird).perchesOnForageGround() ? 2 : 1;
		this.perch = PerchFinder.find(this.bird, centre, radius, 10, PerchFinder.Kind.PERCH, this.bird.position(), false, this.data().perches, effort);
		return this.perch != null;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.claim(this.perch.block(), this.bird, this.now(), 400);
		this.brain().perch = this.perch.block();
		this.flight().landAt(this, this.perch.point(), Urgency.CALM);
	}

	@Override
	public boolean canContinueToUse() {
		return this.flight().status(this) == IntentStatus.ACTIVE;
	}

	@Override
	public void stop() {
		if (this.flight().status(this) != IntentStatus.DONE) {
			this.data().perches.release(this.bird);
			this.brain().nextPerchSearch = this.now() + 40;
		}
		super.stop();
	}
}
