package com.example.fabulousbirds;

import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.visual.BirdVisualState;
import org.jspecify.annotations.Nullable;

/**
 * A mob that flies with the Fabulous Birds flight system: parrots (added by {@code ParrotMixin}) and songbirds.
 * Per-bird state is created lazily, because the vanilla {@code Mob} constructor runs {@code createNavigation}
 * and {@code registerGoals} before any subclass or mixin field initialiser.
 */
public interface FabulousBird {
	/** The flight controller, or null when the mod was disabled when this bird was created. */
	@Nullable BirdFlightControl fabulousbirds$flight();

	BirdBrain fabulousbirds$brain();

	BirdVisualState fabulousbirds$visual();

	/** Species tuning (shyness, foraging, soaring). */
	default BirdProfile fabulousbirds$profile() {
		return BirdProfile.PARROT;
	}

	/** Resting / roosting pose (a parrot's sitting pose). */
	boolean fabulousbirds$resting();

	void fabulousbirds$setResting(boolean resting);
}
