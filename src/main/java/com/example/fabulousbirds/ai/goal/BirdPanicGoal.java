package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import java.util.EnumSet;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.phys.Vec3;

/**
 * Escape: hurt, burning, or startled by the flock alarm. Burst take-off away from the threat, climb out,
 * flee 10–16 blocks, then let the normal goals find a new perch. Tamed parrots flee toward their owner and
 * keep vanilla's teleport-to-owner fallback.
 */
public class BirdPanicGoal extends BirdGoal {
	private long until;
	private int legs;
	private long endedAt = Long.MIN_VALUE / 2;

	public BirdPanicGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE));
	}

	private boolean hurtPanic() {
		DamageSource last = this.bird.getLastDamageSource();
		return last != null && last.is(DamageTypeTags.PANIC_CAUSES) || this.bird.isOnFire() || this.bird.isFreezing();
	}

	@Override
	protected boolean runsInSkyFlock() {
		return true;
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || Birds.orderedToSit(this.bird)) {
			return false;
		}
		if (this.now() - this.endedAt < 40 && this.bird.hurtTime == 0) {
			return false; // just calmed down; only a fresh hit restarts the escape
		}
		return this.hurtPanic() || this.brain().startled(this.now());
	}

	@Override
	public void stop() {
		super.stop();
		this.endedAt = this.now();
	}

	@Override
	public void start() {
		this.claimMovement();
		this.until = this.now() + this.randomBetween(60, 100);
		this.legs = 0;
		if (Birds.resting(this.bird) && !Birds.orderedToSit(this.bird)) {
			Birds.setResting(this.bird, false);
		}
		if (this.bird instanceof com.example.fabulousbirds.entity.WildBird wild) {
			wild.playAlarm();
		}
		this.flee();
	}

	private void flee() {
		Vec3 pos = this.bird.position();
		Vec3 threat = this.threat();
		Vec3 away = horizontal(pos.subtract(threat));
		if (away.lengthSqr() < 1.0E-4) {
			double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
			away = new Vec3(Math.cos(a), 0, Math.sin(a));
		}
		away = away.normalize();
		double jitter = (this.bird.getRandom().nextDouble() - 0.5) * 0.8;
		away = new Vec3(away.x * Math.cos(jitter) - away.z * Math.sin(jitter), 0, away.x * Math.sin(jitter) + away.z * Math.cos(jitter));
		Vec3 target;
		LivingEntity owner = Birds.owner(this.bird);
		if (Birds.isTame(this.bird) && owner != null && owner.level() == this.bird.level() && owner.distanceToSqr(this.bird) < 400) {
			target = owner.position().add(away.scale(3)).add(0, 3, 0);
		} else {
			target = pos.add(away.scale(this.randomBetween(10, 16))).add(0, this.randomBetween(4, 8), 0);
		}
		this.flight().takeOff(target, Urgency.PANIC);
		this.flight().flyTo(this, target, Urgency.PANIC);
	}

	private Vec3 threat() {
		LivingEntity attacker = this.bird.getLastHurtByMob();
		if (attacker != null && this.hurtPanic()) {
			return attacker.position();
		}
		return this.brain().startleFrom.equals(Vec3.ZERO) ? this.bird.position().add(this.bird.getLookAngle()) : this.brain().startleFrom;
	}

	@Override
	public void tick() {
		if (this.bird instanceof TamableAnimal tamable && !tamable.unableToMoveToOwner() && tamable.shouldTryTeleportToOwner()) {
			tamable.tryToTeleportToOwner();
		}
		IntentStatus status = this.flight().status(this);
		if (status == IntentStatus.DONE && this.legs < 1 && this.now() < this.until) {
			this.legs++;
			this.flee(); // keep going a bit further
		}
	}

	@Override
	public boolean canContinueToUse() {
		IntentStatus status = this.flight().status(this);
		return this.now() < this.until && status != IntentStatus.FAILED && (status == IntentStatus.ACTIVE || this.legs < 1);
	}
}
