package com.example.fabulousbirds.world;

import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;

/** Per-level bird services: perch claims, flocks, alarm propagation. Ticked at the end of each level tick. */
public final class BirdLevelData {
	private static final Map<ServerLevel, BirdLevelData> LEVELS = new IdentityHashMap<>();

	public final PerchRegistry perches = new PerchRegistry();
	public final FlockManager flocks = new FlockManager();
	public final StartleQueue startles = new StartleQueue();

	public static BirdLevelData get(final ServerLevel level) {
		return LEVELS.computeIfAbsent(level, l -> new BirdLevelData());
	}

	public static void clear() {
		LEVELS.clear();
	}

	public static void tick(final ServerLevel level) {
		BirdLevelData data = LEVELS.get(level);
		if (data == null) {
			return;
		}
		long now = level.getGameTime();
		data.flocks.tick(now);
		data.startles.tick(now);
		if (now % 200 == 0) {
			data.perches.prune(now);
		}
	}
}
