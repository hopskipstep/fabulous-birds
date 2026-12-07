package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Daytime foraging on the ground: glide down to grass or dirt, then move about, peck and look up.
 * <ul>
 *   <li>Parrots walk a few steps; seagulls stride a bit further across the beach.</li>
 *   <li>Songbirds hop in short chains, peck in quick bursts, and lean to one side to scan the ground (they look
 *       down to the left or right; the renderer turns that head pitch and yaw into a body lean).</li>
 * </ul>
 * The bird stays watchful (players startle it), and the flock forages with its leader.
 */
public class GroundForageGoal extends BirdGoal {
	private enum Bout { WALK, HOPS, PECK, SEARCH, HOP, LOOK }

	private boolean onGround;
	private long sessionUntil;
	private Bout bout = Bout.LOOK;
	private int boutTicks;
	private Vec3 lookAt = Vec3.ZERO;
	private int hopsLeft;
	private int hopCooldown;
	private int pecksLeft;
	private int peckPhase;

	public GroundForageGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP, Goal.Flag.LOOK));
	}

	private boolean daytime() {
		long t = RoutineClock.timeOfDay(this.bird.level());
		return this.phase() == RoutineClock.Phase.DAY && (this.brain().phaseOverride != null || (t >= 1000 && t < 11000));
	}

	/**
	 * Whether a bird starts feeding on the ground now (day, and not raining). Outside these times a songbird on the
	 * grass rests there instead ({@link PerchIdleGoal}), which keeps it watching for players.
	 */
	public static boolean feedingTime(final Mob bird) {
		BirdBrain brain = ((FabulousBird) bird).fabulousbirds$brain();
		long t = RoutineClock.timeOfDay(bird.level());
		return RoutineClock.phase(bird.level(), brain) == RoutineClock.Phase.DAY
			&& (brain.phaseOverride != null || (t >= 1000 && t < 11000)) && !bird.level().isRaining();
	}

	private boolean leaderForaging() {
		BirdBrain brain = this.brain();
		if (!brain.isFollower(this.bird)) {
			return false;
		}
		Mob leader = brain.flock.leader();
		return ((FabulousBird) leader).fabulousbirds$brain().foraging && leader.distanceToSqr(this.bird) < 8 * 8;
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().behaviours.groundForaging || Birds.isTame(this.bird) || Birds.orderedToSit(this.bird)) {
			return false;
		}
		if (this.now() < this.brain().nextForageCheck || !feedingTime(this.bird)) {
			return false;
		}
		this.brain().nextForageCheck = this.now() + 20;
		BirdFlightControl flight = this.flight();
		if (this.brain().isFollower(this.bird)) {
			// Followers forage with their leader, once they are down next to it.
			return flight.landed() && this.leaderForaging() && this.onForageGround();
		}
		if (Birds.profile(this.bird).hops() && flight.landed() && this.onForageGround()) {
			return true; // a songbird down on the grass is there to feed
		}
		boolean free = flight.landed() && this.now() < this.brain().idleCooldownUntil;
		return free && !this.airTrafficFull() && this.playerNearby() && this.bird.getRandom().nextInt(Birds.profile(this.bird).forageOdds()) == 0;
	}

	private boolean onForageGround() {
		return PerchFinder.isForageGround(this.bird, this.bird.level().getBlockState(this.bird.blockPosition().below()));
	}

	@Override
	public void start() {
		this.claimMovement();
		this.sessionUntil = this.now() + (Birds.profile(this.bird).hops() ? this.randomBetween(400, 1000) : this.randomBetween(200, 600));
		this.boutTicks = 0;
		this.brain().foraging = true;
		this.data().perches.release(this.bird);
		if (this.flight().landed() && this.onForageGround()) {
			this.onGround = true;
			return;
		}
		this.onGround = false;
		// Reach down from the canopy: the ground can be well below a perch.
		PerchFinder.Perch spot = PerchFinder.find(this.bird, this.bird.position(), 14, 24, PerchFinder.Kind.GROUND, this.bird.position(), false,
			this.data().perches);
		if (spot == null) {
			this.sessionUntil = this.now();
			return;
		}
		this.flight().landAt(this, spot.point(), Urgency.CALM);
	}

	@Override
	public boolean canContinueToUse() {
		if (this.now() >= this.sessionUntil || !this.daytime()) {
			return false;
		}
		if (!this.onGround) {
			return this.flight().status(this) == IntentStatus.ACTIVE || this.flight().status(this) == IntentStatus.DONE;
		}
		return this.flight().landed() || this.flight().status(this) == IntentStatus.ACTIVE
			|| (this.bout == Bout.HOP || this.bout == Bout.HOPS) && this.boutTicks > 0;
	}

	@Override
	public void tick() {
		if (!this.onGround) {
			if (this.flight().status(this) == IntentStatus.DONE && this.flight().landed()) {
				this.onGround = true;
				this.flight().clearIntent(this);
			}
			return;
		}
		if (this.checkPlayerStartle()) {
			this.sessionUntil = this.now();
			return;
		}
		if (--this.boutTicks <= 0) {
			this.pickBout();
		}
		switch (this.bout) {
			case HOPS -> this.tickHops();
			case PECK -> this.tickPecks();
			case SEARCH, LOOK -> this.bird.getLookControl().setLookAt(this.lookAt.x, this.lookAt.y, this.lookAt.z, 15.0F, 25.0F);
			default -> {
			}
		}
	}

	/** A chain of small two-footed hops, each roughly 0.6 blocks, turning a little between hops. */
	private void tickHops() {
		if (--this.hopCooldown > 0 || this.hopsLeft <= 0 || !this.bird.onGround()) {
			return;
		}
		double yaw = Math.toRadians(this.bird.getYRot()) + (this.bird.getRandom().nextDouble() - 0.5) * 1.6;
		Vec3 dir = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
		Vec3 pos = this.bird.position();
		Vec3 to = Spots.standableBelow(this.bird.level(), pos.x + dir.x * 0.7, pos.y + 1.0, pos.z + dir.z * 0.7, 2);
		if (to == null || Math.abs(to.y - pos.y) > 1.0) {
			this.hopsLeft = 0; // edge or wall: stop hopping this way
			return;
		}
		float deg = (float) Math.toDegrees(yaw);
		this.bird.setYRot(deg);
		this.bird.yBodyRot = deg;
		this.bird.setYHeadRot(deg);
		this.flight().allowGroundHop(10);
		double up = to.y > pos.y + 0.3 ? 0.36 : 0.26;
		this.bird.setDeltaMovement(dir.x * 0.13, up, dir.z * 0.13);
		this.hopsLeft--;
		this.hopCooldown = this.randomBetween(6, 9);
	}

	/**
	 * Quick pecks. Songbirds: the client draws a run of rapid pecks (the body dips and comes up only a little in
	 * between); the bird just faces the spot. Parrots: head down for three ticks, up for two.
	 */
	private void tickPecks() {
		Vec3 look = this.bird.getLookAngle();
		Vec3 ahead = new Vec3(look.x, 0, look.z).normalize();
		Vec3 pos = this.bird.position();
		if (this.bird instanceof com.example.fabulousbirds.entity.WildBird) {
			this.setPecking(true);
			if (++this.peckPhase % 5 == 0 && --this.pecksLeft <= 0) {
				this.boutTicks = 0;
			}
			Vec3 at = pos.add(ahead.scale(0.6)).add(0, -0.3, 0);
			this.bird.getLookControl().setLookAt(at.x, at.y, at.z, 30.0F, 40.0F);
			return;
		}
		boolean down = this.peckPhase++ % 5 < 3;
		if (this.peckPhase % 5 == 0) {
			this.pecksLeft--;
			if (this.pecksLeft <= 0) {
				this.boutTicks = 0;
			}
		}
		Vec3 at = down ? pos.add(ahead.scale(0.3)).add(0, -0.6, 0) : pos.add(ahead.scale(2)).add(0, 0.3, 0);
		this.bird.getLookControl().setLookAt(at.x, at.y, at.z, 30.0F, 70.0F);
	}

	private void lean(final int side) {
		if (this.bird instanceof com.example.fabulousbirds.entity.Songbird songbird) {
			songbird.setLean(side);
		}
	}

	private void pickBout() {
		this.flight().clearIntent(this);
		this.lean(0);
		this.setPecking(false);
		double r = this.bird.getRandom().nextDouble();
		Vec3 pos = this.bird.position();
		Vec3 look = this.bird.getLookAngle();
		Vec3 ahead = new Vec3(look.x, 0, look.z).normalize();
		boolean hopper = Birds.profile(this.bird).hops();
		if (r < 0.4) {
			if (hopper) {
				this.bout = Bout.HOPS;
				this.hopsLeft = this.randomBetween(1, 3);
				this.hopCooldown = 0;
				this.boutTicks = this.hopsLeft * 9 + 4;
			} else {
				this.bout = Bout.WALK;
				double a = Math.atan2(ahead.z, ahead.x) + (this.bird.getRandom().nextDouble() - 0.5) * 2.0;
				// Gulls stride further across the beach than parrots do on the grass.
				double d = Birds.profile(this.bird).perchesOnForageGround() ? 1.5 + this.bird.getRandom().nextDouble() * 3
					: 1 + this.bird.getRandom().nextDouble() * 2;
				Vec3 to = Spots.standableBelow(this.bird.level(), pos.x + Math.cos(a) * d, pos.y + 1, pos.z + Math.sin(a) * d, 2);
				if (to != null && PerchFinder.isForageGround(this.bird, this.bird.level().getBlockState(BlockPos.containing(to).below()))) {
					this.flight().walkTo(this, to, 0.6);
				}
				this.boutTicks = Birds.profile(this.bird).perchesOnForageGround() ? this.randomBetween(30, 55) : this.randomBetween(20, 40);
			}
		} else if (r < 0.7) {
			// Peck at the ground just ahead, a few times in quick succession.
			this.bout = Bout.PECK;
			this.pecksLeft = this.randomBetween(2, 4);
			this.peckPhase = 0;
			this.boutTicks = this.pecksLeft * 5 + 2;
			if (this.bird.getRandom().nextInt(3) == 0 && !this.bird.isSilent() && !hopper) {
				this.bird.playSound(SoundEvents.PARROT_EAT, 0.25F, this.bird.getVoicePitch());
			}
		} else if (r < 0.85 && hopper) {
			// Scan the ground off to one side: head down and turned, so the body leans that way.
			this.bout = Bout.SEARCH;
			double side = (this.bird.getRandom().nextBoolean() ? 1 : -1) * (0.7 + this.bird.getRandom().nextDouble() * 0.5);
			double yaw = Math.atan2(-ahead.x, ahead.z) + side;
			this.lookAt = pos.add(-Math.sin(yaw) * 0.9, -0.4, Math.cos(yaw) * 0.9);
			this.lean(side > 0 ? 1 : -1); // positive yaw offset = to the right
			this.boutTicks = this.randomBetween(15, 30);
		} else if (r < 0.85) {
			this.bout = Bout.HOP;
			this.flight().allowGroundHop(12);
			Vec3 dm = this.bird.getDeltaMovement();
			this.bird.setDeltaMovement(dm.x + ahead.x * 0.12, 0.25, dm.z + ahead.z * 0.12);
			this.boutTicks = 12;
		} else {
			this.bout = Bout.LOOK; // head up, watching
			this.lookAt = pos.add(ahead.scale(4)).add(0, 1.5, 0);
			this.boutTicks = this.randomBetween(15, 40);
		}
	}

	@Override
	public void stop() {
		super.stop();
		this.brain().foraging = false;
		this.lean(0);
		this.setPecking(false);
		this.brain().nextForageCheck = this.now() + 100; // a pause before feeding again
		this.brain().idleCooldownUntil = this.now() + 60; // and, like after a perch session, a window to fly off
	}
}
