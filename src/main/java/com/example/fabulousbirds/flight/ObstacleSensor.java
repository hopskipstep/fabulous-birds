package com.example.fabulousbirds.flight;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Cheap look-ahead: a handful of collider raycasts from the bird's body, refreshed every few ticks.
 * Distances are {@code Double.MAX_VALUE} when the ray hit nothing.
 */
public final class ObstacleSensor {
	private static final double SIDE_ANGLE = Math.toRadians(30);

	public double forward = Double.MAX_VALUE;
	public double left = Double.MAX_VALUE;
	public double right = Double.MAX_VALUE;
	public double up = Double.MAX_VALUE;
	/** Along the flight direction, pitched 30° down: terrain rising ahead. */
	public double downForward = Double.MAX_VALUE;
	/** Straight down, up to {@link #GROUND_RANGE}. */
	public double ground = Double.MAX_VALUE;
	public double forwardRange;

	public static final double GROUND_RANGE = 12.0;
	private int nextUpdate;

	public void invalidate() {
		this.nextUpdate = 0;
	}

	public void update(final Mob mob, final FlightState s, final int tick, final int interval) {
		if (tick < this.nextUpdate) {
			return;
		}
		this.nextUpdate = tick + interval;
		Level level = mob.level();
		Vec3 from = mob.position().add(0, mob.getBbHeight() * 0.5, 0);
		double range = Math.max(3.0, s.speed * 20.0 + 1.0);
		this.forwardRange = range;
		double heading = s.heading;
		double gamma = s.gamma;
		this.forward = cast(level, mob, from, dir(heading, gamma), range);
		this.left = cast(level, mob, from, dir(heading - SIDE_ANGLE, gamma * 0.5), range * 0.7);
		this.right = cast(level, mob, from, dir(heading + SIDE_ANGLE, gamma * 0.5), range * 0.7);
		this.downForward = cast(level, mob, from, dir(heading, Math.toRadians(-30)), range * 0.8);
		this.up = cast(level, mob, from, new Vec3(0, 1, 0), 3.0);
		this.ground = cast(level, mob, mob.position().add(0, 0.05, 0), new Vec3(0, -1, 0), GROUND_RANGE);
	}

	/** Free distance along an arbitrary direction (uncached, for one-off checks). */
	public static double free(final Mob mob, final Vec3 from, final Vec3 direction, final double range) {
		return cast(mob.level(), mob, from, direction.normalize(), range);
	}

	public static boolean clear(final Mob mob, final Vec3 from, final Vec3 to) {
		BlockHitResult hit = mob.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
		return hit.getType() == HitResult.Type.MISS;
	}

	public static Vec3 dir(final double heading, final double gamma) {
		double c = Math.cos(gamma);
		return new Vec3(-Math.sin(heading) * c, Math.sin(gamma), Math.cos(heading) * c);
	}

	private static double cast(final Level level, final Mob mob, final Vec3 from, final Vec3 dir, final double range) {
		Vec3 to = from.add(dir.scale(range));
		BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
		if (hit.getType() == HitResult.Type.MISS) {
			return Double.MAX_VALUE;
		}
		return hit.getLocation().distanceTo(from);
	}
}
