package com.example.fabulousbirds.test;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.world.SkyFlockSpawner;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Big sky flocks: one variant, stay high (never land, never tire), move as one flock, outside the mob cap. */
public class SkyFlockGameTest {
	@GameTest(maxTicks = 1400)
	public void skyFlockStaysUp(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			// The flock roams up to ~80 blocks around its spawn point: keep all of that ticking.
			BlockPos origin = helper.absolutePos(BlockPos.ZERO);
			for (int dx = -7; dx <= 7; dx++) {
				for (int dz = -7; dz <= 7; dz++) {
					helper.getLevel().setChunkForced((origin.getX() >> 4) + dx, (origin.getZ() >> 4) + dz, true);
				}
			}
			Vec3 centre = helper.absoluteVec(new Vec3(8, 0, 8));
			int ground = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) centre.x, (int) centre.z);
			// A player watching from below the flock (other tests leave mock players far away, which would despawn it).
			var watcher = helper.makeMockServerPlayerInLevel();
			watcher.snapTo(centre.x, ground + 1, centre.z, 0, 0);
			List<Songbird> birds = SkyFlockSpawner.spawn(helper.getLevel(), new Vec3(centre.x, ground + 48, centre.z), 20,
				helper.getLevel().getRandom());
			helper.assertValueEqual(birds.size(), 20, "birds spawned");
			// Daytime for these birds whatever the test world's clock says (at night sky flocks leave).
			birds.forEach(b -> ((FabulousBird) b).fabulousbirds$brain().phaseOverride = com.example.fabulousbirds.world.RoutineClock.Phase.DAY);
			Set<Integer> variants = new HashSet<>();
			birds.forEach(b -> variants.add(b.getVariant()));
			helper.assertValueEqual(variants.size(), 1, "variants in the flock");
			helper.assertTrue(birds.get(0).requiresCustomPersistence(), "sky-flock birds must not count toward the ambient mob cap");
			double[] lowest = {Double.MAX_VALUE};
			int[] landedTicks = {0};
			int[] t = {0};
			helper.onEachTick(() -> {
				t[0]++;
				Vec3 mid = birds.stream().filter(Songbird::isAlive).map(Songbird::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / 20);
				watcher.snapTo(mid.x, ground + 1, mid.z, 0, 0);
				for (Songbird b : birds) {
					// Measured against the flat test floor where the flock appeared. The flock aims 40-56 blocks above the
					// heightmap under its next waypoint, which in the test world is skewed by neighbouring test structures
					// and empty columns (up to 15 blocks lower), hence the margin.
					if (t[0] > 40) {
						lowest[0] = Math.min(lowest[0], b.getY() - ground);
					}
					if (!((FabulousBird) b).fabulousbirds$flight().airborne()) {
						landedTicks[0]++;
					}
				}
				if (t[0] == 1000) {
					Set<Object> flocks = new HashSet<>();
					int alive = 0;
					for (Songbird b : birds) {
						if (b.isAlive()) {
							alive++;
							var flock = ((FabulousBird) b).fabulousbirds$brain().flock;
							flocks.add(flock == null ? b : flock.leader());
						}
					}
					helper.assertValueEqual(alive, 20, "birds still there (none despawned with a player close by)");
					helper.assertValueEqual(landedTicks[0], 0, "bird-ticks not flying");
					helper.assertTrue(lowest[0] > 15, "lowest height above the ground " + lowest[0]);
					helper.assertTrue(flocks.size() <= 3, "the birds should move as one flock (or a few): " + flocks.size() + " groups");
					birds.forEach(Songbird::discard);
					watcher.discard();
					helper.succeed();
				}
			});
		});
	}

	/** At night a sky flock leaves even with a player right below it: most birds are gone within a minute. */
	@GameTest(maxTicks = 1400)
	public void skyFlockLeavesAtNight(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Vec3 centre = helper.absoluteVec(new Vec3(8, 0, 8));
			int ground = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) centre.x, (int) centre.z);
			var watcher = helper.makeMockServerPlayerInLevel();
			watcher.snapTo(centre.x, ground + 1, centre.z, 0, 0);
			List<Songbird> birds = SkyFlockSpawner.spawn(helper.getLevel(), new Vec3(centre.x, ground + 48, centre.z), 20,
				helper.getLevel().getRandom());
			birds.forEach(b -> ((FabulousBird) b).fabulousbirds$brain().phaseOverride = com.example.fabulousbirds.world.RoutineClock.Phase.NIGHT);
			java.util.Set<Long> forced = new java.util.HashSet<>();
			int[] t = {0};
			helper.onEachTick(() -> {
				t[0]++;
				BirdTestRig.keepLoaded(helper, birds, forced);
				// The player keeps right below the flock (well within the 96 blocks that keep it by day).
				List<Songbird> alive = birds.stream().filter(Songbird::isAlive).toList();
				if (!alive.isEmpty()) {
					Vec3 mid = alive.stream().map(Songbird::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / alive.size());
					watcher.snapTo(mid.x, ground + 1, mid.z, 0, 0);
				}
				if (t[0] == 1200) {
					// About 1 in 400 per tick: after 1200 ticks some 5% are expected to be left.
					helper.assertTrue(alive.size() <= 5, "most of the sky flock should have left at night, left: " + alive.size());
					birds.forEach(Songbird::discard);
					watcher.discard();
					BirdTestRig.unload(helper, forced);
					helper.succeed();
				}
			});
		});
	}

	/**
	 * Sleeping through the night: only 100 dark ticks (lying in bed), then it is day again. The flock still leaves, and
	 * while it does it no longer counts toward the sky flocks around the player. It used to lose a few birds in the dark
	 * and keep the rest for the whole next day.
	 */
	@GameTest(maxTicks = 1500)
	public void skyFlockLeavesWhenTheNightIsSleptThrough(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Vec3 centre = helper.absoluteVec(new Vec3(8, 0, 8));
			int ground = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) centre.x, (int) centre.z);
			var watcher = helper.makeMockServerPlayerInLevel();
			watcher.snapTo(centre.x, ground + 1, centre.z, 0, 0);
			List<Songbird> birds = SkyFlockSpawner.spawn(helper.getLevel(), new Vec3(centre.x, ground + 48, centre.z), 20,
				helper.getLevel().getRandom());
			birds.forEach(b -> ((FabulousBird) b).fabulousbirds$brain().phaseOverride = com.example.fabulousbirds.world.RoutineClock.Phase.NIGHT);
			java.util.Set<Long> forced = new java.util.HashSet<>();
			int[] t = {0};
			helper.onEachTick(() -> {
				t[0]++;
				BirdTestRig.keepLoaded(helper, birds, forced);
				List<Songbird> alive = birds.stream().filter(Songbird::isAlive).toList();
				if (!alive.isEmpty()) {
					Vec3 mid = alive.stream().map(Songbird::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / alive.size());
					watcher.snapTo(mid.x, ground + 1, mid.z, 0, 0);
				}
				if (t[0] == 100) {
					helper.assertTrue(alive.size() >= 10, "too many gone after only 100 dark ticks: " + alive.size() + " left");
					alive.forEach(b -> ((FabulousBird) b).fabulousbirds$brain().phaseOverride = com.example.fabulousbirds.world.RoutineClock.Phase.DAY);
				}
				if (t[0] == 1400) {
					// 1 in 400 per tick over 1400 ticks: some 3% are expected to be left.
					helper.assertTrue(alive.size() <= 5, "the sky flock should have kept leaving by day, left: " + alive.size());
					birds.forEach(Songbird::discard);
					watcher.discard();
					BirdTestRig.unload(helper, forced);
					helper.succeed();
				}
			});
		});
	}

	/** Two sky flocks close together stay two flocks: birds only flock with their own sky flock. */
	@GameTest(maxTicks = 600)
	public void twoSkyFlocksStaySeparate(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Vec3 centre = helper.absoluteVec(new Vec3(8, 0, 8));
			int ground = helper.getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING, (int) centre.x, (int) centre.z);
			var watcher = helper.makeMockServerPlayerInLevel();
			watcher.snapTo(centre.x, ground + 1, centre.z, 0, 0);
			List<Songbird> a = SkyFlockSpawner.spawn(helper.getLevel(), new Vec3(centre.x - 6, ground + 46, centre.z), 16, helper.getLevel().getRandom());
			List<Songbird> b = SkyFlockSpawner.spawn(helper.getLevel(), new Vec3(centre.x + 6, ground + 46, centre.z), 16, helper.getLevel().getRandom());
			int[] t = {0};
			helper.onEachTick(() -> {
				watcher.snapTo(centre.x, ground + 1, centre.z, 0, 0);
				if (++t[0] % 20 != 0) {
					return;
				}
				for (Songbird bird : a) {
					var flock = ((FabulousBird) bird).fabulousbirds$brain().flock;
					if (flock != null) {
						for (var member : flock.members()) {
							helper.assertFalse(b.contains(member), "a bird of the second sky flock joined the first one");
						}
					}
				}
				if (t[0] == 400) {
					a.forEach(Songbird::discard);
					b.forEach(Songbird::discard);
					watcher.discard();
					helper.succeed();
				}
			});
		});
	}
}
