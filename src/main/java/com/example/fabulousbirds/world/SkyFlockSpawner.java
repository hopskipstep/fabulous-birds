package com.example.fabulousbirds.world;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.entity.SongbirdVariant;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.registry.ModEntities;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Now and then a big songbird flock (16-24 birds, one variant) appears high in the sky near a player, by day, over a
 * biome where songbirds live; up to {@code songbirds.sky_flocks_max} (2) at a time around a player, 64+ blocks apart. Its birds never land (see {@code SkyFlockGoal}); they despawn like other songbirds
 * once no player is near.
 */
public final class SkyFlockSpawner {
	private static final int INTERVAL = 1200; // one roll per player and minute

	private SkyFlockSpawner() {
	}

	public static void tick(final ServerLevel level) {
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		if (!cfg.enabled || !cfg.songbirds.skyFlocks || cfg.songbirds.skyFlockChancePerMinute <= 0 || level.getGameTime() % INTERVAL != 0) {
			return;
		}
		if (!level.getGameRules().get(GameRules.SPAWN_MOBS) || !level.isBrightOutside() || level.isRaining()) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator() && level.getRandom().nextDouble() < cfg.songbirds.skyFlockChancePerMinute) {
				trySpawnNear(level, player.position(), level.getRandom());
			}
		}
	}

	/** Spawns a sky flock somewhere around {@code near}; returns its birds, or an empty list if there was no good place. */
	public static List<Songbird> trySpawnNear(final ServerLevel level, final Vec3 near, final RandomSource random) {
		FabulousBirdsConfig.SkyFlocks cfg = FabulousBirdsConfig.get().skyFlocks;
		// At most sky_flocks_max sky flocks within 160 blocks (counted by where each flock appeared; every bird of a
		// flock shares that point, also when the flock has split up). Players close together share them. Flocks that
		// are leaving (they have seen the night) don't count.
		List<Songbird> skyBirds = level.getEntitiesOfClass(Songbird.class, new AABB(near, near).inflate(160, 384, 160),
			b -> ((FabulousBird) b).fabulousbirds$brain().skyFlock && !((FabulousBird) b).fabulousbirds$brain().skyLeaving);
		java.util.Set<Vec3> flocks = new java.util.HashSet<>();
		for (Songbird b : skyBirds) {
			Vec3 anchor = ((FabulousBird) b).fabulousbirds$brain().skyAnchor;
			flocks.add(anchor != null ? anchor : b.position());
		}
		if (flocks.size() >= FabulousBirdsConfig.get().songbirds.skyFlocksMax) {
			return List.of();
		}
		for (int tries = 0; tries < 6; tries++) {
			double a = random.nextDouble() * Math.PI * 2;
			double d = cfg.minDistance + random.nextDouble() * (cfg.maxDistance - cfg.minDistance);
			Vec3 centre = spawnPoint(level, near.x + Math.cos(a) * d, near.z + Math.sin(a) * d, random);
			// Not on top of a flock that is already there.
			if (centre != null && skyBirds.stream().noneMatch(b -> horizontalDistanceSqr(b.position(), centre) < 64 * 64)) {
				return spawn(level, centre, cfg.minSize + random.nextInt(cfg.maxSize - cfg.minSize + 1), random);
			}
		}
		return List.of();
	}

	private static double horizontalDistanceSqr(final Vec3 a, final Vec3 b) {
		double dx = a.x - b.x;
		double dz = a.z - b.z;
		return dx * dx + dz * dz;
	}

	/** A point at sky-flight altitude over this column, if the chunk is loaded and songbirds live in its biome. */
	private static @Nullable Vec3 spawnPoint(final ServerLevel level, final double x, final double z, final RandomSource random) {
		BlockPos column = BlockPos.containing(x, 0, z);
		if (!level.hasChunkAt(column)) {
			return null;
		}
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, column.getX(), column.getZ());
		BlockPos surface = new BlockPos(column.getX(), ground, column.getZ());
		boolean songbirdBiome = level.getChunkSource().getGenerator().getMobsAt(level, level.structureManager(), MobCategory.AMBIENT, surface)
			.unwrap().stream().anyMatch(data -> data.value().type() == ModEntities.SONGBIRD);
		if (!songbirdBiome) {
			return null;
		}
		FabulousBirdsConfig.SkyFlights sky = FabulousBirdsConfig.get().skyFlights;
		int altitude = sky.minAltitude + random.nextInt(Math.max(1, sky.maxAltitude - sky.minAltitude + 1));
		double y = Math.min(ground + altitude, level.getMaxY() - 8);
		return new Vec3(x, y, z);
	}

	/** {@code count} songbirds of one variant in a loose cloud around {@code centre}, already gliding one way. */
	public static List<Songbird> spawn(final ServerLevel level, final Vec3 centre, final int count, final RandomSource random) {
		Songbird.FlockGroupData group = new Songbird.FlockGroupData(SongbirdVariant.random(random));
		double heading = random.nextDouble() * Math.PI * 2;
		List<Songbird> birds = new java.util.ArrayList<>();
		for (int i = 0; i < count; i++) {
			Songbird bird = ModEntities.SONGBIRD.create(level, EntitySpawnReason.EVENT);
			if (bird == null) {
				continue;
			}
			double x = centre.x + (random.nextDouble() - 0.5) * 6;
			double y = centre.y + (random.nextDouble() - 0.5) * 3;
			double z = centre.z + (random.nextDouble() - 0.5) * 6;
			bird.snapTo(x, y, z, (float) Math.toDegrees(heading), 0);
			bird.finalizeSpawn(level, level.getCurrentDifficultyAt(bird.blockPosition()), EntitySpawnReason.EVENT, group);
			BirdBrain brain = ((FabulousBird) bird).fabulousbirds$brain();
			brain.skyFlock = true;
			brain.skyAnchor = centre;
			level.addFreshEntity(bird);
			var flight = ((FabulousBird) bird).fabulousbirds$flight();
			if (flight != null) {
				flight.forceState(FlightMode.GLIDE, 0.24 + random.nextDouble() * 0.04, heading + (random.nextDouble() - 0.5) * 0.3, 0);
			}
			birds.add(bird);
		}
		return birds;
	}
}
