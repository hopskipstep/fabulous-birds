package com.example.fabulousbirds.world;

import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Whether a landing spot sits in a closed pocket of air (a gap inside a canopy, a closed room, a cave) that a bird
 * outside it can't get into. A bounded flood fill through blocks without a collision shape: in open air it stops after
 * {@link #LIMIT} cells, so it is cheap and only ever says "closed" when it is certain.
 */
public final class AirPocket {
	/** Pockets bigger than this count as open (a bird could find its way in). */
	public static final int LIMIT = 300;
	private static final int[][] MOVES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

	private AirPocket() {
	}

	/**
	 * True when the air above {@code spot} is a closed pocket of under {@link #LIMIT} cells that doesn't reach the
	 * bird at {@code bird}.
	 */
	public static boolean closed(final Level level, final Vec3 spot, final Vec3 bird) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		BlockPos start = BlockPos.containing(spot.x, spot.y + 0.3, spot.z);
		if (!open(level, cursor, start.getX(), start.getY(), start.getZ())) {
			start = start.above(); // the spot is on a slab or a carpet: its air starts a block up
			if (!open(level, cursor, start.getX(), start.getY(), start.getZ())) {
				return false; // can't judge from here
			}
		}
		BlockPos from = BlockPos.containing(bird.x, bird.y + 0.3, bird.z);
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		LongOpenHashSet seen = new LongOpenHashSet();
		queue.enqueue(start.asLong());
		seen.add(start.asLong());
		while (!queue.isEmpty()) {
			if (seen.size() > LIMIT) {
				return false;
			}
			long node = queue.dequeueLong();
			int x = BlockPos.getX(node);
			int y = BlockPos.getY(node);
			int z = BlockPos.getZ(node);
			if (Math.abs(x - from.getX()) <= 1 && Math.abs(y - from.getY()) <= 1 && Math.abs(z - from.getZ()) <= 1) {
				return false; // the bird is in the same pocket
			}
			for (int[] m : MOVES) {
				int nx = x + m[0];
				int ny = y + m[1];
				int nz = z + m[2];
				if (ny >= level.getMaxY() || ny < level.getMinY()) {
					return false; // open to the sky (or the void)
				}
				long next = BlockPos.asLong(nx, ny, nz);
				if (!seen.contains(next)) {
					cursor.set(nx, ny, nz);
					if (!level.hasChunkAt(cursor)) {
						return false;
					}
					if (open(level, cursor, nx, ny, nz)) {
						seen.add(next);
						queue.enqueue(next);
					}
				}
			}
		}
		return true;
	}

	private static boolean open(final Level level, final BlockPos.MutableBlockPos cursor, final int x, final int y, final int z) {
		cursor.set(x, y, z);
		BlockState state = level.getBlockState(cursor);
		return state.getCollisionShape(level, cursor).isEmpty() && state.getFluidState().isEmpty();
	}
}
