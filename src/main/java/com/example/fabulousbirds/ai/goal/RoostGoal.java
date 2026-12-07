package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dusk and night. At dusk the bird flies to its roost: the remembered one if it is still good (site fidelity),
 * otherwise a high, covered perch in the canopy. A flock roosts together, because followers land near their
 * leader. At night the bird sits tight and only a real threat (being hurt) moves it.
 */
public class RoostGoal extends BirdGoal {
	private @Nullable BlockPos roost;
	private boolean seated;
	private int attempts;
	private long nextRetry;

	public RoostGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
	}

	private boolean ownerAround() {
		LivingEntity owner = Birds.owner(this.bird);
		return Birds.isTame(this.bird) && owner != null && owner.level() == this.bird.level() && owner.distanceToSqr(this.bird) < 24 * 24;
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().behaviours.routine || Birds.orderedToSit(this.bird) || this.ownerAround()) {
			return false;
		}
		RoutineClock.Phase phase = this.phase();
		if (phase == RoutineClock.Phase.DAY) {
			return false;
		}
		// Followers come along with their leader (FlockGoal); once down they just stay put.
		return !this.brain().isFollower(this.bird) || this.flight().landed();
	}

	@Override
	public boolean canContinueToUse() {
		return this.phase() != RoutineClock.Phase.DAY && !Birds.orderedToSit(this.bird) && !this.ownerAround() && this.attempts < 4;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.seated = false;
		this.attempts = 0;
		this.roost = null;
		if (this.brain().isFollower(this.bird) || this.settledInCover()) {
			this.roost = this.bird.blockPosition().below();
			return;
		}
		this.chooseRoost();
	}

	/** Already standing on a perch with leaves overhead: this will do. */
	private boolean settledInCover() {
		if (!this.flight().landed()) {
			return false;
		}
		BlockPos below = this.bird.blockPosition().below();
		if (!PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(below))) {
			return false;
		}
		for (int up = 2; up <= 5; up++) {
			if (!this.bird.level().getBlockState(below.above(up)).isAir()) {
				return true;
			}
		}
		return false;
	}

	private void chooseRoost() {
		this.attempts++;
		BlockPos home = this.brain().roostHome;
		Vec3 spot = null;
		if (home != null && home.distSqr(this.bird.blockPosition()) < 48 * 48 && this.bird.level().hasChunkAt(home)
			&& PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(home)) && Spots.standableTop(this.bird.level(), home)
			&& !this.data().perches.claimedByOther(home, this.bird, this.now())) {
			spot = Spots.topOf(this.bird.level(), home);
			this.roost = home;
		} else {
			PerchFinder.Perch perch = PerchFinder.find(this.bird, this.bird.position(), this.cfg().routine.roostRadius, 12,
				PerchFinder.Kind.PERCH, this.bird.position(), true, this.data().perches, 2);
			if (perch != null) {
				spot = perch.point();
				this.roost = perch.block();
			}
		}
		this.nextRetry = this.now() + 40;
		if (spot != null) {
			this.data().perches.claim(this.roost, this.bird, this.now(), 1200);
			this.brain().perch = this.roost;
			this.flight().landAt(this, spot, Urgency.NORMAL);
		}
	}

	@Override
	public void tick() {
		IntentStatus status = this.flight().status(this);
		if (status == IntentStatus.FAILED || this.roost == null && this.now() >= this.nextRetry) {
			this.chooseRoost(); // nothing found yet (or the landing failed): look again
			return;
		}
		if (!this.flight().landed() || status == IntentStatus.ACTIVE) {
			return;
		}
		if (this.roost != null && this.every(100)) {
			this.data().perches.claim(this.roost, this.bird, this.now(), 1200);
		}
		if (this.phase() == RoutineClock.Phase.NIGHT && !this.seated) {
			this.seated = true;
			Birds.setResting(this.bird, true);
			BlockPos standing = this.bird.blockPosition().below();
			if (PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(standing))) {
				this.brain().roostHome = standing;
			}
		} else if (this.seated && !Birds.resting(this.bird)) {
			Birds.setResting(this.bird, true); // re-applied after a chunk reload (TamableAnimal resets it on load)
		}
	}

	@Override
	public void stop() {
		super.stop();
		if (this.seated && !Birds.orderedToSit(this.bird)) {
			Birds.setResting(this.bird, false);
		}
		this.seated = false;
	}
}
