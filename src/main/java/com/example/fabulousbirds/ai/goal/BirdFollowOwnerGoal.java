package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.phys.Vec3;

/**
 * Tamed parrots follow their owner by flying: trail a little behind and above them, then land nearby (a
 * perch if there is one) once the owner stops. Vanilla's teleport-to-owner fallback is kept.
 */
public class BirdFollowOwnerGoal extends BirdGoal {
	private final Parrot parrot;
	private static final double START = 6.0;
	private static final double STOP = 3.0;
	private int recalc;
	private boolean landing;

	public BirdFollowOwnerGoal(final Parrot bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		this.parrot = bird;
	}

	private LivingEntity owner() {
		return this.parrot.getOwner();
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.parrot.isTame() || this.parrot.unableToMoveToOwner()) {
			return false;
		}
		LivingEntity owner = this.owner();
		return owner != null && !owner.isSpectator() && owner.level() == this.parrot.level() && this.parrot.distanceToSqr(owner) > START * START;
	}

	@Override
	public boolean canContinueToUse() {
		LivingEntity owner = this.owner();
		if (owner == null || this.parrot.unableToMoveToOwner() || owner.level() != this.parrot.level()) {
			return false;
		}
		if (this.landing) {
			return this.flight().status(this) == IntentStatus.ACTIVE;
		}
		return this.parrot.distanceToSqr(owner) > STOP * STOP || this.flight().airborne();
	}

	@Override
	public void start() {
		this.claimMovement();
		this.recalc = 0;
		this.landing = false;
	}

	@Override
	public void tick() {
		LivingEntity owner = this.owner();
		if (owner == null) {
			return;
		}
		this.bird.getLookControl().setLookAt(owner, 10.0F, this.parrot.getMaxHeadXRot());
		if (--this.recalc > 0) {
			return;
		}
		this.recalc = 5;
		if (this.parrot.shouldTryTeleportToOwner()) {
			this.parrot.tryToTeleportToOwner();
			return;
		}
		double dist = this.parrot.distanceTo(owner);
		Vec3 ownerVel = owner.position().subtract(owner.xo, owner.yo, owner.zo);
		boolean ownerStill = ownerVel.horizontalDistance() < 0.05;
		if (dist > 5 || !ownerStill) {
			this.landing = false;
			Vec3 trail = owner.position().subtract(ownerVel.scale(10)).add(0, 2.5, 0);
			this.flight().flyTo(this, trail, dist > 12 ? Urgency.URGENT : Urgency.NORMAL);
		} else if (!this.landing) {
			PerchFinder.Perch spot = PerchFinder.find(this.bird, owner.position(), 4, 3, PerchFinder.Kind.PERCH, owner.position(), false,
				this.data().perches);
			if (spot == null) {
				spot = PerchFinder.find(this.bird, owner.position(), 4, 3, PerchFinder.Kind.ANY, owner.position(), false, this.data().perches);
			}
			if (spot != null) {
				this.landing = true;
				this.data().perches.claim(spot.block(), this.bird, this.now(), 400);
				this.brain().perch = spot.block();
				this.flight().landAt(this, spot.point(), Urgency.CALM);
			}
		}
	}
}
