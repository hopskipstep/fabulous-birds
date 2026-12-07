package com.example.fabulousbirds;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import org.jspecify.annotations.Nullable;

/** Small helpers so the shared goals work for tamable parrots and wild-only songbirds alike. */
public final class Birds {
	private Birds() {
	}

	public static boolean isTame(final Mob bird) {
		return bird instanceof TamableAnimal t && t.isTame();
	}

	public static boolean orderedToSit(final Mob bird) {
		return bird instanceof TamableAnimal t && t.isOrderedToSit();
	}

	public static @Nullable LivingEntity owner(final Mob bird) {
		return bird instanceof TamableAnimal t ? t.getOwner() : null;
	}

	public static boolean resting(final Mob bird) {
		return bird instanceof FabulousBird b && b.fabulousbirds$resting();
	}

	public static void setResting(final Mob bird, final boolean resting) {
		if (bird instanceof FabulousBird b) {
			b.fabulousbirds$setResting(resting);
		}
	}

	public static BirdProfile profile(final Mob bird) {
		return bird instanceof FabulousBird b ? b.fabulousbirds$profile() : BirdProfile.PARROT;
	}

	/** Night, and birds are quiet at night (config {@code all_birds.quiet_nights}); a gametest phase override counts. */
	public static boolean quietNow(final Mob bird) {
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		if (!cfg.enabled || !cfg.allBirds.quietNights) {
			return false;
		}
		if (bird instanceof FabulousBird fb && fb.fabulousbirds$brain().phaseOverride != null) {
			return fb.fabulousbirds$brain().phaseOverride == com.example.fabulousbirds.world.RoutineClock.Phase.NIGHT;
		}
		return com.example.fabulousbirds.world.RoutineClock.isNight(bird.level());
	}

	/** {@link #quietNow(Mob)} for sounds that have no bird entity (shoulder parrots, mob imitation). */
	public static boolean quietNight(final net.minecraft.world.level.Level level) {
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		return cfg.enabled && cfg.allBirds.quietNights && com.example.fabulousbirds.world.RoutineClock.isNight(level);
	}

	/** Whether a bird at this squared distance is still drawn (config {@code client.render_distance} × Entity Distance). */
	public static boolean withinRenderDistance(final double distanceSqr) {
		double range = FabulousBirdsConfig.get().client.renderDistance * Entity.getViewScale();
		return distanceSqr < range * range;
	}
}
