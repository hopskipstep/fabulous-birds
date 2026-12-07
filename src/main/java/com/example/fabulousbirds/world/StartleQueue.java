package com.example.fabulousbirds.world;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Alarm propagation: when one bird is startled, the alarm spreads outward through nearby wild parrots
 * at {@code 2 + startle_ticks_per_block · distance} ticks, so a flock lifts off in a visible wave.
 */
public final class StartleQueue {
	private record Pending(Mob bird, long fireAt, Vec3 threat) {
	}

	private final List<Pending> pending = new ArrayList<>();

	/** Startles {@code source} now and schedules every wild parrot within range. */
	public void startle(final Mob source, final Vec3 threat, final long now, final Iterable<Mob> candidates) {
		FabulousBirdsConfig.Flocking cfg = FabulousBirdsConfig.get().flocking;
		fire(source, threat, now);
		if (!FabulousBirdsConfig.get().behaviours.flocking) {
			return;
		}
		double r2 = cfg.startleRadius * cfg.startleRadius;
		for (Mob other : candidates) {
			if (other == source || Birds.isTame(other) || !other.isAlive()) {
				continue;
			}
			double d2 = other.distanceToSqr(source);
			if (d2 > r2) {
				continue;
			}
			BirdBrain brain = ((FabulousBird) other).fabulousbirds$brain();
			if (brain.startleCooldownUntil > now) {
				continue;
			}
			brain.startleCooldownUntil = now + 100;
			long delay = Math.round(2 + cfg.startleTicksPerBlock * Math.sqrt(d2));
			this.pending.add(new Pending(other, now + delay, threat));
		}
	}

	private static void fire(final Mob bird, final Vec3 threat, final long now) {
		BirdBrain brain = ((FabulousBird) bird).fabulousbirds$brain();
		brain.startledAt = now;
		brain.startleFrom = threat;
		brain.startleCooldownUntil = Math.max(brain.startleCooldownUntil, now + 100);
	}

	public void tick(final long now) {
		Iterator<Pending> it = this.pending.iterator();
		while (it.hasNext()) {
			Pending p = it.next();
			if (p.fireAt <= now) {
				it.remove();
				if (p.bird.isAlive()) {
					fire(p.bird, p.threat, now);
				}
			}
		}
	}

	public int size() {
		return this.pending.size();
	}
}
