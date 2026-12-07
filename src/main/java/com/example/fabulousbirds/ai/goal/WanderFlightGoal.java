package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Bored of this perch: fly to another tree 12–28 blocks away (tamed birds: somewhere near the owner) and land
 * there. If there is nowhere new to go, take a short loop flight and come back.
 */
public class WanderFlightGoal extends BirdGoal {
	private Vec3 home = Vec3.ZERO;
	private boolean loop;
	private boolean returning;

	public WanderFlightGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || this.brain().isFollower(this.bird) || !this.flight().landed() || this.now() >= this.brain().idleCooldownUntil
			|| Birds.orderedToSit(this.bird) || this.airTrafficFull()) {
			return false;
		}
		if (!Birds.isTame(this.bird) && this.phase() != RoutineClock.Phase.DAY) {
			return false;
		}
		// Far from any player, birds mostly stay put (cheap and unseen).
		return this.playerNearby() || this.bird.getRandom().nextInt(4) == 0;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.home = this.bird.position();
		this.loop = false;
		this.returning = false;
		Vec3 centre;
		int radius;
		LivingEntity owner = Birds.owner(this.bird);
		if (Birds.isTame(this.bird) && owner != null && owner.level() == this.bird.level()) {
			centre = owner.position();
			radius = 8;
		} else if (!PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(this.bird.blockPosition().below()))) {
			// On plain ground: parrots would rather sit up in a tree, so look close by first.
			centre = this.home;
			radius = this.cfg().perching.searchRadius;
		} else {
			double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
			double d = this.randomBetween(12, 28);
			centre = this.home.add(Math.cos(a) * d, 0, Math.sin(a) * d);
			radius = 10;
		}
		// Small birds often leave a perch to feed on the ground.
		boolean toGround = this.cfg().behaviours.groundForaging && this.bird.getRandom().nextDouble() < Birds.profile(this.bird).groundPreference();
		PerchFinder.Kind kind = toGround ? PerchFinder.Kind.GROUND : PerchFinder.Kind.PERCH;
		PerchFinder.Perch perch = this.cfg().behaviours.perching || toGround
			? PerchFinder.find(this.bird, centre, radius, toGround ? 24 : 10, kind, centre, false, this.data().perches) : null;
		if (perch != null && perch.point().distanceToSqr(this.home) > 4) {
			this.data().perches.claim(perch.block(), this.bird, this.now(), 600);
			this.brain().perch = perch.block();
			this.flight().landAt(this, perch.point(), Urgency.NORMAL);
		} else {
			// Nowhere new: a loop out and back.
			this.loop = true;
			double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
			Vec3 out = this.home.add(Math.cos(a) * 9, 3 + this.bird.getRandom().nextInt(3), Math.sin(a) * 9);
			this.flight().flyTo(this, out, Urgency.CALM);
		}
	}

	@Override
	public void tick() {
		if (this.loop && !this.returning && this.flight().status(this) == IntentStatus.DONE) {
			this.returning = true;
			this.flight().landAt(this, this.home, Urgency.CALM);
		}
	}

	@Override
	public boolean canContinueToUse() {
		IntentStatus status = this.flight().status(this);
		return status == IntentStatus.ACTIVE || (this.loop && !this.returning && status == IntentStatus.DONE);
	}
}
