package com.example.fabulousbirds;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Per-species behaviour tuning.
 *
 * @param soars              rides thermals (parrots yes; small songbirds do not soar)
 * @param forageOdds         ground foraging starts on 1 in {@code forageOdds} checks in the window after a perch session
 * @param startleScale       multiplies the player distance that startles the bird (small birds are shier)
 * @param groundIdleFraction perch-idle length on bare ground relative to a perch (songbirds like the ground)
 * @param skyFlights         now and then flies high (40–56 blocks above the ground) before coming down again
 * @param groundPreference   chance that a flight away from a perch goes to the ground (foraging) instead of a perch
 * @param hops               moves on the ground by hopping (small birds) rather than walking
 * @param staminaScale       multiplies the stamina flapping costs (small birds sustain flapping flight far longer)
 * @param perchIdleScale     multiplies the time spent sitting on a perch
 * @param swims              floats on water and takes off from it (gulls) instead of bursting out of it at once
 * @param forageGround       blocks the bird forages on (and, for shore birds, also sits on like a perch)
 * @param flockLeaveChance   chance per flock rebuild (every 10 ticks) that the bird goes off on its own for a while
 */
public record BirdProfile(boolean soars, int forageOdds, double startleScale, double groundIdleFraction, boolean skyFlights,
	double groundPreference, boolean hops, double staminaScale, double perchIdleScale, boolean swims, TagKey<Block> forageGround,
	double flockLeaveChance) {
	/** Sand, gravel and the rocks of a stony shore: where seagulls spawn, walk, forage and sit. */
	public static final TagKey<Block> SHORE = TagKey.create(Registries.BLOCK, FabulousBirds.id("seagull_spawnable_on"));

	// Parrots and songbirds forage on natural soil: grass, dirt, podzol, moss, mud.
	public static final BirdProfile PARROT = new BirdProfile(true, 8, 1.0, 0.5, false, 0.0, false, 1.0, 1.0, false,
		BlockTags.SUBSTRATE_OVERWORLD, 0.0);
	public static final BirdProfile SONGBIRD = new BirdProfile(false, 2, 1.4, 1.0, true, 0.45, true, 0.35, 0.5, false,
		BlockTags.SUBSTRATE_OVERWORLD, 0.0);
	/**
	 * About 75 s in a flock on average before a gull goes off alone (one in 150 rebuilds). Gulls loaf about: rests 2.5
	 * times as long as a parrot's (25-150 s, half as long again on a post or a rock).
	 */
	public static final BirdProfile SEAGULL = new BirdProfile(true, 3, 0.8, 1.0, false, 0.6, false, 0.6, 2.5, true, SHORE, 1.0 / 150);

	/** Shore birds also sit on their forage ground the way other birds sit on a perch. */
	public boolean perchesOnForageGround() {
		return this.swims;
	}
}
