package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Time on a perch (or on the ground): look around, preen, rest for a while, hop along the branch (seagulls instead
 * stroll a few blocks across the beach), keep an eye on approaching players. Ends after 10–60 s (followers stay as long as their leader does). Then other
 * goals get a window to wander, soar or forage.
 */
public class PerchIdleGoal extends BirdGoal {
	private enum Action { LOOK, PREEN, REST, HOP, WALK }

	/** How far away a player still catches a resting bird's eye (as vanilla's look-at-player goal). */
	private static final double WATCH_RANGE = 8.0;

	private long until;
	private Action action = Action.LOOK;
	private int actionTicks;
	private Vec3 lookAt = Vec3.ZERO;
	/** A player the bird keeps an eye on during a LOOK action (the look-at-player goal can't push this goal aside). */
	private @Nullable Player watched;
	private boolean sat;
	private long landedAt;

	public PerchIdleGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.flight().landed() || this.now() < this.brain().idleCooldownUntil || Birds.orderedToSit(this.bird)) {
			return false;
		}
		// Hopping birds on grass or dirt feed there (GroundForageGoal) rather than sit about; out of feeding time (rain,
		// early morning, evening) they rest there like anywhere else, and keep watching for players.
		return !(Birds.profile(this.bird).hops() && this.cfg().behaviours.groundForaging && !Birds.isTame(this.bird)
			&& GroundForageGoal.feedingTime(this.bird)
			&& PerchFinder.isForageGround(this.bird, this.bird.level().getBlockState(this.bird.blockPosition().below())));
	}

	@Override
	public void start() {
		this.claimMovement();
		int min = this.cfg().perching.minPerchTicks;
		int max = this.cfg().perching.maxPerchTicks;
		BlockPos standingOn = this.bird.blockPosition().below();
		boolean onPerch = PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(standingOn));
		// On the bare ground a parrot does not linger: it soon looks for somewhere better (WanderFlightGoal).
		double groundFraction = Birds.profile(this.bird).groundIdleFraction();
		double perchScale = Birds.profile(this.bird).perchIdleScale();
		int length;
		if (Birds.profile(this.bird).perchesOnForageGround()) {
			// Gulls loaf about for a long time wherever they are (beach, rock or water), longest on a post or a rock.
			boolean lookout = PerchFinder.isLookout(this.bird.level().getBlockState(standingOn));
			length = (int) (this.randomBetween(min, max) * perchScale * (lookout ? 1.5 : 1.0));
		} else {
			length = onPerch ? (int) (this.randomBetween(min, max) * perchScale)
				: this.randomBetween((int) (min * groundFraction), (int) Math.max(min * groundFraction, Math.min(max, min * 1.5 * groundFraction * 2)));
		}
		if (this.brain().isFollower(this.bird)) {
			length *= 3; // followers leave when the leader does (FlockGoal), not on their own
		}
		this.until = this.now() + length;
		this.landedAt = this.now();
		this.actionTicks = 0;
		this.sat = false;
		if (onPerch) {
			this.data().perches.claim(standingOn, this.bird, this.now(), length + 40);
			this.brain().perch = standingOn;
		}
	}

	@Override
	public boolean canContinueToUse() {
		boolean hopping = (this.action == Action.HOP || this.action == Action.WALK) && this.flight().status(this) == IntentStatus.ACTIVE;
		return this.now() < this.until && (this.flight().landed() || hopping) && !Birds.orderedToSit(this.bird);
	}

	@Override
	public void tick() {
		if (this.checkPlayerStartle()) {
			this.until = this.now(); // the panic goal takes it from here
			return;
		}
		if (--this.actionTicks <= 0) {
			this.pickAction();
		}
		switch (this.action) {
			case LOOK, PREEN -> {
				Player p = this.watched;
				if (this.action == Action.LOOK && p != null && p.isAlive() && !p.isSpectator() && p.distanceToSqr(this.bird) < WATCH_RANGE * WATCH_RANGE) {
					this.bird.getLookControl().setLookAt(p, 10.0F, 30.0F);
				} else {
					this.bird.getLookControl().setLookAt(this.lookAt.x, this.lookAt.y, this.lookAt.z, 8.0F, 30.0F);
				}
			}
			case HOP, WALK -> {
				if (this.flight().status(this) != IntentStatus.ACTIVE) {
					this.actionTicks = Math.min(this.actionTicks, 5);
				}
			}
			case REST -> {
			}
		}
	}

	private void pickAction() {
		if (this.sat) {
			Birds.setResting(this.bird, false);
			this.sat = false;
		}
		this.flight().clearIntent(this);
		this.watched = null;
		double r = this.bird.getRandom().nextDouble();
		Vec3 pos = this.bird.position();
		// Gulls stroll about a lot: less looking and preening, and walks where other birds hop.
		boolean walker = Birds.profile(this.bird).perchesOnForageGround();
		if (walker && r >= 0.3 && r < 0.75 && this.tryWalk()) {
			this.action = Action.WALK;
			this.actionTicks = 120;
		} else if (r < 0.45) {
			this.action = Action.LOOK;
			double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
			this.lookAt = pos.add(Math.cos(a) * 4, this.bird.getEyeHeight() + (this.bird.getRandom().nextDouble() - 0.6) * 3, Math.sin(a) * 4);
			this.actionTicks = this.randomBetween(20, 60);
			// A player nearby draws the bird's eye more often than not.
			Player near = this.level().getNearestPlayer(this.bird, WATCH_RANGE);
			if (near != null && !near.isSpectator() && this.bird.getRandom().nextFloat() < 0.6F) {
				this.watched = near;
				this.actionTicks = this.randomBetween(40, 80);
			}
		} else if (r < 0.7) {
			// Preening: head turned back and down to its own flank.
			this.action = Action.PREEN;
			double yaw = Math.toRadians(this.bird.yBodyRot + (this.bird.getRandom().nextBoolean() ? 140 : -140));
			this.lookAt = pos.add(-Math.sin(yaw) * 0.6, 0.15, Math.cos(yaw) * 0.6);
			this.actionTicks = this.randomBetween(20, 40);
		} else if (r < 0.85 && !walker && this.tryHop()) {
			this.action = Action.HOP;
			this.actionTicks = 60;
		} else if (!Birds.isTame(this.bird) && this.now() - this.landedAt > 200) {
			this.action = Action.REST;
			this.sat = true;
			Birds.setResting(this.bird, true);
			this.actionTicks = this.randomBetween(100, 300);
		} else {
			this.action = Action.LOOK;
			this.lookAt = pos.add(this.bird.getLookAngle().scale(4));
			this.actionTicks = 30;
		}
	}

	/**
	 * Seagulls: walk 2–5 blocks in some direction, over the same kind of ground (sand, gravel, shore stone). A gull on a
	 * post or a wall stays up there, and one on a rock only walks on to other rock.
	 */
	private boolean tryWalk() {
		Vec3 pos = this.bird.position();
		BlockState under = this.bird.level().getBlockState(this.bird.blockPosition().below());
		if (PerchFinder.isPost(under)) {
			return false;
		}
		boolean onRock = PerchFinder.isRock(under);
		for (int attempt = 0; attempt < 4; attempt++) {
			double a = this.bird.getRandom().nextDouble() * Math.PI * 2;
			double d = 2 + this.bird.getRandom().nextDouble() * 3;
			Vec3 to = Spots.standableBelow(this.bird.level(), pos.x + Math.cos(a) * d, pos.y + 1.2, pos.z + Math.sin(a) * d, 3);
			if (to == null || Math.abs(to.y - pos.y) > 1.1) {
				continue;
			}
			BlockPos ground = BlockPos.containing(to).below();
			BlockState there = this.bird.level().getBlockState(ground);
			if (PerchFinder.isPerchBlock(this.bird, there) && (!onRock || PerchFinder.isRock(there))
				&& !this.data().perches.claimedByOther(ground, this.bird, this.now())) {
				this.flight().walkTo(this, to, 0.7);
				return true;
			}
		}
		return false;
	}

	/** Hop to a neighbouring spot on the same kind of perch (along the branch, the next fence post). */
	private boolean tryHop() {
		BlockPos below = this.bird.blockPosition().below();
		boolean onPerch = PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(below));
		for (int attempt = 0; attempt < 4; attempt++) {
			int dx = this.randomBetween(-2, 2);
			int dz = this.randomBetween(-2, 2);
			if (dx == 0 && dz == 0) {
				continue;
			}
			for (int dy = 1; dy >= -1; dy--) {
				BlockPos b = below.offset(dx, dy, dz);
				if (Spots.standableTop(this.bird.level(), b) && (!onPerch || PerchFinder.isPerchBlock(this.bird, this.bird.level().getBlockState(b)))
					&& !this.data().perches.claimedByOther(b, this.bird, this.now())) {
					this.data().perches.claim(b, this.bird, this.now(), (int) Math.max(40, this.until - this.now() + 40));
					this.brain().perch = onPerch ? b : this.brain().perch;
					this.flight().landAt(this, Spots.topOf(this.bird.level(), b), Urgency.CALM);
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public void stop() {
		super.stop();
		if (this.sat && !Birds.orderedToSit(this.bird)) {
			Birds.setResting(this.bird, false);
		}
		this.sat = false;
		this.watched = null;
		this.brain().idleCooldownUntil = this.now() + 60;
	}
}
