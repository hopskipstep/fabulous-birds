package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import java.util.EnumSet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.parrot.Parrot;

/**
 * Tamed parrots fly to an idle owner's shoulder and flutter onto it. The vanilla LandOnOwnersShoulderGoal
 * still does the actual mounting (when the bounding boxes touch), so walking into a parrot keeps working too.
 */
public class ShoulderLandingGoal extends BirdGoal {
	private final Parrot parrot;
	private int ticks;

	public ShoulderLandingGoal(final Parrot bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
		this.parrot = bird;
	}

	private ServerPlayer owner() {
		return this.parrot.getOwner() instanceof ServerPlayer p ? p : null;
	}

	private boolean ownerAccepts(final ServerPlayer owner) {
		return owner.onGround() && !owner.isSpectator() && !owner.getAbilities().flying && !owner.isInWater() && !owner.isInPowderSnow
			&& !owner.isPassenger() && (owner.getShoulderEntityLeft().isEmpty() || owner.getShoulderEntityRight().isEmpty());
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().parrots.shoulderLanding || !this.parrot.isTame() || this.parrot.isOrderedToSit()
			|| this.parrot.isLeashed() || !this.parrot.canSitOnShoulder() || this.now() < this.brain().nextShoulderTry) {
			return false;
		}
		ServerPlayer owner = this.owner();
		if (owner == null || owner.level() != this.parrot.level() || !this.ownerAccepts(owner) || this.parrot.distanceToSqr(owner) > 16 * 16) {
			return false;
		}
		double speed = owner.position().subtract(owner.xo, owner.yo, owner.zo).horizontalDistance();
		if (speed > 0.02) {
			this.brain().ownerIdleSince = this.now();
			return false;
		}
		// The owner has been standing still for a few seconds: now and then, come over.
		return this.now() - this.brain().ownerIdleSince > 60 && this.parrot.getRandom().nextInt(10) == 0;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.ticks = 0;
		ServerPlayer owner = this.owner();
		int side = owner != null && owner.getShoulderEntityLeft().isEmpty() ? 1 : -1;
		if (owner != null) {
			this.flight().landOnEntity(this, owner, side, Urgency.NORMAL);
		}
	}

	@Override
	public void tick() {
		this.ticks++;
		ServerPlayer owner = this.owner();
		if (owner != null) {
			this.bird.getLookControl().setLookAt(owner, 10.0F, this.parrot.getMaxHeadXRot());
		}
	}

	@Override
	public boolean canContinueToUse() {
		ServerPlayer owner = this.owner();
		return owner != null && this.ticks < 300 && this.ownerAccepts(owner) && this.flight().status(this) == IntentStatus.ACTIVE
			&& this.parrot.distanceToSqr(owner) < 24 * 24;
	}

	@Override
	public void stop() {
		super.stop();
		this.brain().nextShoulderTry = this.now() + 400;
	}
}
