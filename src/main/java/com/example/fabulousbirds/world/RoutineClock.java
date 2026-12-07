package com.example.fabulousbirds.world;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.ai.BirdBrain;
import net.minecraft.world.level.Level;

/** Day / dusk / night for the bird routine, from the dimension's default world clock. */
public final class RoutineClock {
	public enum Phase { DAY, DUSK, NIGHT }

	private RoutineClock() {
	}

	public static Phase phase(final Level level, final BirdBrain brain) {
		if (brain.phaseOverride != null) {
			return brain.phaseOverride;
		}
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		if (!cfg.behaviours.routine || level.dimensionType().hasFixedTime()) {
			return Phase.DAY;
		}
		long t = timeOfDay(level);
		if (inRange(t, cfg.routine.nightStart, cfg.routine.dawn)) {
			return Phase.NIGHT;
		}
		if (inRange(t, cfg.routine.duskStart, cfg.routine.nightStart)) {
			return Phase.DUSK;
		}
		return Phase.DAY;
	}

	/** Night by the routine's clock (night start until dawn), whether or not the routine behaviour is on. */
	public static boolean isNight(final Level level) {
		if (level.dimensionType().hasFixedTime()) {
			return false;
		}
		FabulousBirdsConfig.Routine routine = FabulousBirdsConfig.get().routine;
		return inRange(timeOfDay(level), routine.nightStart, routine.dawn);
	}

	public static long timeOfDay(final Level level) {
		return Math.floorMod(level.getDefaultClockTime(), 24000L);
	}

	/** {@code from <= t < to} on a 24000-tick circle. */
	private static boolean inRange(final long t, final int from, final int to) {
		return from <= to ? t >= from && t < to : t >= from || t < to;
	}
}
