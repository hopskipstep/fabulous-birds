package com.example.fabulousbirds.world;

import com.example.fabulousbirds.BirdProfile;
import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.flight.ObstacleSensor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Finds a place to land by sampling random columns around a centre and scoring each standable top.
 *
 * <p>Score terms: how much the species likes the spot (height for tree birds; posts and rocks for gulls), clear
 * approach lanes, distance, crowding (claims by other birds), canopy cover (tree birds at night), plus a little noise.
 *
 * <p>Cost is bounded: at most {@code samples} columns and a block-lookup budget per search. Lane raycasts
 * run only for the best few candidates.
 */
public final class PerchFinder {
	public enum Kind {
		/** Perch blocks only (leaves, logs, fences, walls by default). */
		PERCH,
		/** Natural ground for foraging (dirt-like blocks). */
		GROUND,
		/** Anything standable (followers landing next to their leader). */
		ANY
	}

	public record Perch(BlockPos block, Vec3 point, double score) {
	}

	private record Candidate(BlockPos block, Vec3 point, double base) {
	}

	private static final int BLOCK_BUDGET = 700;
	private static @Nullable List<String> cachedTagNames;
	private static List<TagKey<Block>> cachedTags = List.of();

	private PerchFinder() {
	}

	public static List<TagKey<Block>> perchTags() {
		List<String> names = FabulousBirdsConfig.get().perching.perchTags;
		if (names != cachedTagNames) {
			List<TagKey<Block>> tags = new ArrayList<>();
			for (String name : names) {
				Identifier id = Identifier.tryParse(name.startsWith("#") ? name.substring(1) : name);
				if (id == null) {
					FabulousBirds.LOGGER.warn("Ignoring invalid perch tag '{}'", name);
					continue;
				}
				tags.add(TagKey.create(Registries.BLOCK, id));
			}
			cachedTags = List.copyOf(tags);
			cachedTagNames = names;
		}
		return cachedTags;
	}

	public static boolean isPerchBlock(final BlockState state) {
		for (TagKey<Block> tag : perchTags()) {
			if (state.is(tag)) {
				return true;
			}
		}
		return false;
	}

	/** Natural soil: grass, dirt, podzol, moss, mud (in 26.3 the plain dirt tag no longer includes grass blocks). */
	public static boolean isForageGround(final BlockState state) {
		return state.is(BlockTags.SUBSTRATE_OVERWORLD);
	}

	/** Where this species forages: soil for parrots and songbirds, the beach and shore rocks for gulls. */
	public static boolean isForageGround(final Mob bird, final BlockState state) {
		return state.is(Birds.profile(bird).forageGround());
	}

	/**
	 * A perch for this species: the configured perch blocks. Shore birds also sit on their sand and rocks, but never in
	 * the leaves of a tree (posts, walls and logs are fine).
	 */
	public static boolean isPerchBlock(final Mob bird, final BlockState state) {
		BirdProfile profile = Birds.profile(bird);
		if (profile.perchesOnForageGround()) {
			return state.is(profile.forageGround()) || isPerchBlock(state) && !state.is(BlockTags.LEAVES);
		}
		return isPerchBlock(state);
	}

	/** Bare rock of a stony shore (as opposed to sand, gravel, snow or clay). */
	public static boolean isRock(final BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE)
			|| state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE);
	}

	/** A gull's favourite place to stand: a fence post or a wall, or else a rock. */
	public static boolean isLookout(final BlockState state) {
		return isPost(state) || isRock(state);
	}

	/** A fence post or a wall (gulls stand on these rather than walk about). */
	public static boolean isPost(final BlockState state) {
		return state.is(BlockTags.FENCES) || state.is(BlockTags.WALLS);
	}

	/**
	 * How much this species likes perching here. Tree birds like it high (up to 8 blocks above the ground). Gulls like
	 * a post or a harbour wall far best (one within reach beats the open beach next to the gull), then a rock, then the
	 * open beach; a little height helps, but nothing like a treetop.
	 */
	private static double perchPreference(final Mob bird, final BlockState state, final double height) {
		if (!Birds.profile(bird).perchesOnForageGround()) {
			return Math.min(height, 8) / 8;
		}
		double spot = isPost(state) ? 1.5 : isRock(state) ? 0.6 : 0;
		return spot + 0.3 * Math.min(height, 3) / 3;
	}

	/**
	 * @param center    search centre
	 * @param radius    horizontal radius
	 * @param vertical  how far above and below the centre to look
	 * @param near      prefer spots close to this point (usually the bird, or the flock leader)
	 * @param night     score canopy cover (roosting)
	 */
	public static @Nullable Perch find(final Mob bird, final Vec3 center, final int radius, final int vertical, final Kind kind,
		final Vec3 near, final boolean night, final PerchRegistry registry) {
		return find(bird, center, radius, vertical, kind, near, night, registry, 1);
	}

	/**
	 * @param effort search effort multiplier: the dense near field grows to {@code 6·effort} blocks and the
	 *               random samples to {@code samples·effort} (roost searches, which run once per dusk, use 2)
	 */
	public static @Nullable Perch find(final Mob bird, final Vec3 center, final int radius, final int vertical, final Kind kind,
		final Vec3 near, final boolean night, final PerchRegistry registry, final int effort) {
		Level level = bird.level();
		RandomSource random = bird.getRandom();
		long now = level.getGameTime();
		int samples = FabulousBirdsConfig.get().perching.samples * effort;
		int budget = BLOCK_BUDGET * effort;
		List<Candidate> candidates = new ArrayList<>();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		// Near field: every column's top surface (cheap through the heightmap), so thin perches such as a single
		// fence post are not missed by random sampling.
		int dense = Math.min(radius, 6 * effort);
		int cx = (int) Math.floor(center.x);
		int cz = (int) Math.floor(center.z);
		for (int dx = -dense; dx <= dense; dx++) {
			for (int dz = -dense; dz <= dense; dz++) {
				if (dx * dx + dz * dz > dense * dense) {
					continue;
				}
				int x = cx + dx;
				int z = cz + dz;
				pos.set(x, 0, z);
				if (!level.hasChunkAt(pos)) {
					continue;
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
				if (Math.abs(y - center.y) > vertical) {
					continue;
				}
				pos.setY(y);
				budget--;
				BlockState state = level.getBlockState(pos);
				Candidate c = candidate(bird, level, pos, state, kind, near, night, registry, random, now,
					level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
				if (c != null) {
					candidates.add(c);
				}
			}
		}

		for (int i = 0; i < samples && budget > 0; i++) {
			double a = random.nextDouble() * Math.PI * 2;
			double r = Math.sqrt(random.nextDouble()) * radius;
			int x = (int) Math.floor(center.x + Math.cos(a) * r);
			int z = (int) Math.floor(center.z + Math.sin(a) * r);
			pos.set(x, 0, z);
			if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) {
				continue;
			}
			int top = Math.min((int) Math.floor(center.y) + vertical, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1);
			int bottom = Math.max((int) Math.floor(center.y) - vertical, level.getMinY());
			int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			int found = 0;
			int airRun = 0; // empty-collision blocks directly above the current one
			for (int up = 2; up >= 1; up--) {
				pos.setY(top + up);
				budget--;
				if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
					airRun++;
				} else {
					airRun = 0;
				}
			}
			for (int y = top; y >= bottom && budget > 0 && found < 3; y--) {
				budget--;
				pos.setY(y);
				BlockState state = level.getBlockState(pos);
				if (!state.getFluidState().isEmpty()) {
					break;
				}
				VoxelShape shape = BirdShapes.collision(level, pos, state);
				if (shape.isEmpty()) {
					airRun++;
					continue;
				}
				boolean standable = airRun >= 2 && shape.max(Direction.Axis.Y) >= 0.5;
				airRun = 0;
				if (!standable) {
					continue;
				}
				boolean ok = switch (kind) {
					case PERCH -> isPerchBlock(bird, state);
					case GROUND -> isForageGround(bird, state) && y < ground;
					case ANY -> true;
				};
				if (!ok) {
					continue;
				}
				BlockPos block = pos.immutable();
				if (registry.claimedByOther(block, bird, now)) {
					continue;
				}
				Vec3 point = new Vec3(x + 0.5, y + shape.max(Direction.Axis.Y), z + 0.5);
				if (night) {
					budget -= 3; // the canopy check
				}
				candidates.add(new Candidate(block, point, score(bird, level, block, state, point, kind, near, night, registry, random, now, ground)));
				found++;
				airRun = 0;
			}
		}
		if (candidates.isEmpty()) {
			return null;
		}

		// Approach lanes only for the best few.
		candidates.sort((x, y) -> Double.compare(y.base, x.base));
		List<Perch> best = new ArrayList<>();
		for (int i = 0; i < Math.min(6, candidates.size()); i++) {
			Candidate c = candidates.get(i);
			int lanes = lanes(bird, c.point);
			double score = c.base + 0.6 * lanes / 8.0 - (lanes == 0 ? 0.7 : 0);
			best.add(new Perch(c.block, c.point, score));
		}
		best.sort((x, y) -> Double.compare(y.score, x.score));
		return FabulousBirdsConfig.get().flight.skipUnreachable ? firstReachable(bird, best) : best.getFirst();
	}

	/** A landing spot that could not be reached is avoided this long. */
	public static final int UNREACHABLE_TICKS = 1200;

	/**
	 * The first of {@code perches} (best first) that isn't in a closed pocket of air the bird is outside of. Only spots
	 * out of the bird's sight get the (bounded) pocket check, at most three. Spots found closed off are remembered for
	 * a minute.
	 */
	public static @Nullable Perch firstReachable(final Mob bird, final List<Perch> perches) {
		int checks = 0;
		long now = bird.level().getGameTime();
		Vec3 eye = bird.position().add(0, bird.getBbHeight() * 0.5, 0);
		for (Perch perch : perches) {
			if (checks >= 3 || ObstacleSensor.clear(bird, eye, perch.point.add(0, 0.5, 0))) {
				return perch;
			}
			checks++;
			if (!AirPocket.closed(bird.level(), perch.point, bird.position())) {
				return perch;
			}
			if (bird instanceof FabulousBird fb) {
				fb.fabulousbirds$brain().markUnreachable(perch.block, now + UNREACHABLE_TICKS);
			}
		}
		return null;
	}

	/** Scores the top of {@code pos} (already known to have room above) or returns null if it does not qualify. */
	private static @Nullable Candidate candidate(final Mob bird, final Level level, final BlockPos.MutableBlockPos pos, final BlockState state,
		final Kind kind, final Vec3 near, final boolean night, final PerchRegistry registry, final RandomSource random, final long now,
		final int ground) {
		if (!state.getFluidState().isEmpty()) {
			return null;
		}
		VoxelShape shape = BirdShapes.collision(level, pos, state);
		if (shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.5) {
			return null;
		}
		boolean ok = switch (kind) {
			case PERCH -> isPerchBlock(bird, state);
			case GROUND -> isForageGround(bird, state) && pos.getY() < ground;
			case ANY -> true;
		};
		if (!ok) {
			return null;
		}
		BlockPos block = pos.immutable();
		if (registry.claimedByOther(block, bird, now) || !Spots.standableTop(level, block)) {
			return null;
		}
		if (bird instanceof FabulousBird fb && fb.fabulousbirds$brain().isUnreachable(block, now)
			&& FabulousBirdsConfig.get().flight.skipUnreachable) {
			return null;
		}
		Vec3 point = new Vec3(block.getX() + 0.5, block.getY() + shape.max(Direction.Axis.Y), block.getZ() + 0.5);
		return new Candidate(block, point, score(bird, level, block, state, point, kind, near, night, registry, random, now, ground));
	}

	private static double score(final Mob bird, final Level level, final BlockPos block, final BlockState state, final Vec3 point,
		final Kind kind, final Vec3 near, final boolean night, final PerchRegistry registry, final RandomSource random, final long now,
		final int ground) {
		double height = Math.max(0, point.y - ground);
		double base = (kind == Kind.PERCH ? perchPreference(bird, state, height) : 0)
			- 0.8 * point.distanceTo(near) / 16.0
			- 1.5 * registry.crowdNear(block, 1, bird, now)
			+ 0.2 * random.nextDouble();
		if (night && !Birds.profile(bird).perchesOnForageGround()) { // tree birds roost under leaves; gulls sleep in the open
			int cover = 0;
			for (int up = 2; up <= 4; up++) {
				if (level.getBlockState(block.above(up)).is(BlockTags.LEAVES)) {
					cover++;
				}
			}
			base += 0.8 * cover / 3.0;
		}
		return base;
	}

	/** Number of the 8 horizontal directions with a clear 3.5-block glide path in. */
	public static int lanes(final Mob bird, final Vec3 point) {
		Vec3 from = point.add(0, 0.6, 0);
		int n = 0;
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4;
			Vec3 to = from.add(Math.cos(a) * 3.5, 1.0, Math.sin(a) * 3.5);
			if (ObstacleSensor.clear(bird, from, to)) {
				n++;
			}
		}
		return n;
	}
}
