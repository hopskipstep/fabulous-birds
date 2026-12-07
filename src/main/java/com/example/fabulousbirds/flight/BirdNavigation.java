package com.example.fabulousbirds.flight;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flying navigation for a bird with a turn radius. Vanilla feeds the move control the next path node every
 * tick, which makes a glider circle each node. This class gives the autopilot a point a little way ahead on
 * the path instead (pure-pursuit look-ahead).
 *
 * <ul>
 *   <li>A node counts as reached within a radius that scales with the turn radius.</li>
 *   <li>A node the bird has already passed is skipped.</li>
 *   <li>Every few ticks, nodes in direct line of sight are skipped too ("string pulling").</li>
 * </ul>
 *
 * Extends {@link FlyingPathNavigation} because {@code FollowOwnerGoal} and {@code FollowMobGoal} require that type.
 */
public class BirdNavigation extends FlyingPathNavigation {
	public BirdNavigation(final Mob mob, final Level level) {
		super(mob, level);
	}

	private @Nullable BirdFlightControl flight() {
		return this.mob.getMoveControl() instanceof BirdFlightControl control ? control : null;
	}

	@Override
	public void tick() {
		BirdFlightControl flight = this.flight();
		if (flight == null) {
			super.tick();
			return;
		}
		this.tick++;
		if (this.hasDelayedRecomputation) {
			this.recomputePath();
		}
		if (this.isDone()) {
			return;
		}
		if (this.canUpdatePath()) {
			this.followThePath();
		}
		if (!this.isDone() && this.path != null) {
			flight.followNavigation(this.lookAhead(flight), this.speedModifier);
		}
	}

	@Override
	protected void followThePath() {
		BirdFlightControl flight = this.flight();
		if (flight == null || this.path == null) {
			super.followThePath();
			return;
		}
		Path path = this.path;
		Vec3 pos = this.mob.position();
		double turn = flight.turnRadius();
		double accept = Math.max(1.0, 0.6 * turn);
		Vec3 vel = new Vec3(flight.state.vx, 0, flight.state.vz);
		while (!path.isDone()) {
			Vec3 node = path.getNextEntityPos(this.mob);
			double dx = node.x - pos.x;
			double dz = node.z - pos.z;
			double hd = Math.sqrt(dx * dx + dz * dz);
			double vd = Math.abs(node.y - pos.y);
			boolean close = hd < accept && vd < 1.5;
			boolean last = path.getNextNodeIndex() + 1 >= path.getNodeCount();
			boolean behind = !last && flight.airborne() && hd < 2 * turn + 1 && vel.lengthSqr() > 1.0E-4
				&& dx * vel.x + dz * vel.z < 0;
			if (close || behind) {
				path.advance();
			} else {
				break;
			}
		}
		if (!path.isDone() && this.tick % 4 == 0 && flight.airborne()) {
			int next = path.getNextNodeIndex();
			for (int k = Math.min(next + 4, path.getNodeCount() - 1); k > next; k--) {
				if (this.canMoveDirectly(pos, path.getEntityPosAtNode(this.mob, k))) {
					path.setNextNodeIndex(k);
					break;
				}
			}
		}
		this.doStuckDetection(pos);
	}

	/**
	 * A point about {@code max(3, 8V, 1.6·turn radius)} blocks ahead along the remaining path. Pure pursuit needs
	 * a look-ahead of at least the turn radius, or every aim point lies inside the turn circle.
	 */
	private Vec3 lookAhead(final BirdFlightControl flight) {
		Path path = this.path;
		Vec3 pos = this.mob.position();
		double remaining = flight.airborne() ? Math.max(3.0, Math.max(flight.state.speed * 8.0, 1.6 * flight.turnRadius())) : 1.5;
		Vec3 from = pos;
		for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
			Vec3 node = path.getEntityPosAtNode(this.mob, i);
			double seg = from.distanceTo(node);
			if (seg >= remaining) {
				return from.add(node.subtract(from).scale(remaining / seg));
			}
			remaining -= seg;
			from = node;
		}
		return from;
	}

	@Override
	public void stop() {
		super.stop();
		BirdFlightControl flight = this.flight();
		if (flight != null) {
			flight.clearIntent(BirdFlightControl.NAV);
		}
	}
}
