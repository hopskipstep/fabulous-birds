package com.example.fabulousbirds.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import org.jspecify.annotations.Nullable;

/**
 * Finds an unopened buried treasure chest near a point: a container whose loot table is still the buried treasure one.
 * Natural buried treasure keeps that loot table until a player opens the chest (the loot is rolled then), so an opened
 * or emptied chest no longer counts. It only looks through the block entities of loaded chunks, so it is cheap.
 */
public final class TreasureFinder {
	private TreasureFinder() {
	}

	/** The nearest unopened buried treasure chest within {@code radius} blocks of {@code centre}, or null. */
	public static @Nullable BlockPos find(final ServerLevel level, final BlockPos centre, final int radius) {
		int minCx = SectionPos.blockToSectionCoord(centre.getX() - radius);
		int maxCx = SectionPos.blockToSectionCoord(centre.getX() + radius);
		int minCz = SectionPos.blockToSectionCoord(centre.getZ() - radius);
		int maxCz = SectionPos.blockToSectionCoord(centre.getZ() + radius);
		BlockPos best = null;
		double bestDist = (double) radius * radius;
		for (int cx = minCx; cx <= maxCx; cx++) {
			for (int cz = minCz; cz <= maxCz; cz++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity be : chunk.getBlockEntities().values()) {
					if (unopened(be)) {
						double d = be.getBlockPos().distSqr(centre);
						if (d <= bestDist) {
							bestDist = d;
							best = be.getBlockPos();
						}
					}
				}
			}
		}
		return best;
	}

	/** Whether the chest at {@code pos} is still an unopened buried treasure chest. */
	public static boolean stillThere(final ServerLevel level, final BlockPos pos) {
		return level.isLoaded(pos) && unopened(level.getBlockEntity(pos));
	}

	private static boolean unopened(final @Nullable BlockEntity be) {
		return be instanceof RandomizableContainerBlockEntity container && BuiltInLootTables.BURIED_TREASURE.equals(container.getLootTable());
	}
}
