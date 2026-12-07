package com.example.fabulousbirds.entity;

import net.minecraft.util.RandomSource;

/**
 * Songbird looks: ten hand-made variants, each one texture on the shared model
 * ({@code textures/entity/songbird/variant_<id>.png}). A flock shares one variant.
 */
public final class SongbirdVariant {
	public static final int COUNT = 10;
	private static final int NONE = -1;

	/**
	 * The variant of the natural spawn attempt running right now ({@code NaturalSpawner.spawnCategoryForPosition}),
	 * or {@link #NONE}. Vanilla starts a fresh group for each of an attempt's three packs; this keeps them one colour.
	 * Spawning runs on the server thread only.
	 */
	private static int attemptVariant = NONE;
	private static boolean inAttempt;

	private SongbirdVariant() {
	}

	/** Any stored value mapped into 0..COUNT-1 (older saves stored a different, packed number). */
	public static int sanitize(final int id) {
		return Math.floorMod(id, COUNT);
	}

	public static int random(final RandomSource random) {
		return random.nextInt(COUNT);
	}

	/** Called around each natural spawn attempt (see {@code NaturalSpawnerMixin}). */
	public static void beginSpawnAttempt() {
		inAttempt = true;
		attemptVariant = NONE;
	}

	public static void endSpawnAttempt() {
		inAttempt = false;
		attemptVariant = NONE;
	}

	/** The current spawn attempt's variant (picked on first use), or a fresh random one outside an attempt. */
	public static int forSpawnAttempt(final RandomSource random) {
		if (!inAttempt) {
			return random(random);
		}
		if (attemptVariant == NONE) {
			attemptVariant = random(random);
		}
		return attemptVariant;
	}
}
