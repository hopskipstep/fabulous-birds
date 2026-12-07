package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.brain;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.entity.SongbirdVariant;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.registry.ModEntities;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Songbirds: the hand-made variants, spawning in flocks, and the shared flight system on a new mob. */
public class SongbirdGameTest {
	/** Stored variants always map onto one of the variant textures (older saves stored a different number). */
	@GameTest
	public void variantRange(final GameTestHelper helper) {
		for (int id : new int[] {0, 7, 8, -1, 252575745, Integer.MIN_VALUE}) {
			int v = SongbirdVariant.sanitize(id);
			helper.assertTrue(v >= 0 && v < SongbirdVariant.COUNT, "variant " + id + " mapped to " + v);
		}
		helper.assertValueEqual(SongbirdVariant.sanitize(5), 5, "valid ids are kept");
		helper.succeed();
	}

	/** Using the spawn egg on the floor spawns a songbird; the egg is listed in the Spawn Eggs creative tab. */
	@GameTest
	public void spawnEggSpawnsASongbird(final GameTestHelper helper) {
		BlockPos floor = new BlockPos(2, 1, 2);
		helper.setBlock(floor, Blocks.STONE);
		net.minecraft.world.entity.player.Player player = helper.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
			new net.minecraft.world.item.ItemStack(com.example.fabulousbirds.registry.ModItems.SONGBIRD_SPAWN_EGG));
		helper.useBlock(floor, player);
		helper.assertValueEqual(helper.getEntities(ModEntities.SONGBIRD).size(), 1, "songbirds spawned by the egg");

		net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(helper.getLevel().enabledFeatures(), true,
			helper.getLevel().registryAccess());
		net.minecraft.world.item.CreativeModeTab tab = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB
			.getValueOrThrow(net.minecraft.world.item.CreativeModeTabs.SPAWN_EGGS);
		helper.assertTrue(tab.getDisplayItems().stream().anyMatch(stack -> stack.is(com.example.fabulousbirds.registry.ModItems.SONGBIRD_SPAWN_EGG)),
			"the songbird spawn egg is in the Spawn Eggs tab");
		helper.succeed();
	}

	/** One flock shares one variant; across many flocks every variant turns up. */
	@GameTest
	public void flocksShareAVariant(final GameTestHelper helper) {
		boolean[] seen = new boolean[SongbirdVariant.COUNT];
		for (int g = 0; g < 200; g++) {
			SpawnGroupData data = null;
			int first = -1;
			for (int i = 0; i < 4; i++) {
				Songbird bird = ModEntities.SONGBIRD.create(helper.getLevel(), EntitySpawnReason.NATURAL);
				data = bird.finalizeSpawn(helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(BlockPos.ZERO), EntitySpawnReason.NATURAL, data);
				if (first < 0) {
					first = bird.getVariant();
				} else {
					helper.assertValueEqual(bird.getVariant(), first, "flock members share the variant");
				}
				bird.discard();
			}
			seen[first] = true;
		}
		for (int v = 0; v < SongbirdVariant.COUNT; v++) {
			helper.assertTrue(seen[v], "variant " + v + " never spawned in 200 flocks");
		}
		helper.succeed();
	}

	/** Natural spawning: by day on grass or leaves, never at night. */
	@GameTest(padding = 48, skyAccess = true)
	public void spawnRules(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			helper.setBlock(4, 12, 4, Blocks.GRASS_BLOCK);
			BlockPos pos = helper.absolutePos(new BlockPos(4, 13, 4));
			// The sky brightness updates on the level tick, so give each time change a few ticks.
			helper.startSequence()
				.thenExecute(() -> helper.setTime(6000))
				.thenIdle(3)
				.thenExecute(() -> helper.assertTrue(Songbird.checkSongbirdSpawnRules(ModEntities.SONGBIRD, helper.getLevel(), EntitySpawnReason.NATURAL,
					pos, helper.getLevel().getRandom()), "should spawn on grass by day"))
				.thenExecute(() -> helper.setTime(18000))
				.thenIdle(3)
				.thenExecute(() -> helper.assertTrue(!Songbird.checkSongbirdSpawnRules(ModEntities.SONGBIRD, helper.getLevel(), EntitySpawnReason.NATURAL,
					pos, helper.getLevel().getRandom()), "should not spawn at night"))
				.thenExecute(() -> helper.setTime(6000))
				.thenSucceed();
		});
	}

	/** The shared flight system on the new mob: approach, flare, settle onto a fence post. */
	@GameTest(maxTicks = 400, padding = 48, skyAccess = true)
	public void songbirdLandsOnFence(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 8);
			helper.setBlock(4, 13, 4, Blocks.OAK_FENCE);
			helper.setBlock(4, 14, 4, Blocks.OAK_FENCE);
			Songbird bird = BirdTestRig.songbird(helper, 4, 22, -12);
			BirdFlightControl f = flight(bird);
			BlockPos post = helper.absolutePos(new BlockPos(4, 14, 4));
			f.forceState(FlightMode.FLAP, 0.24, 0, 0);
			f.landAt(TEST, new Vec3(post.getX() + 0.5, post.getY() + 1.0, post.getZ() + 0.5), Urgency.NORMAL);
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE && bird.onGround(), "landing not done: " + f.describe());
				helper.assertTrue(helper.getLevel().getBlockState(BlockPos.containing(bird.getX(), bird.getY() - 0.6, bird.getZ())).is(Blocks.OAK_FENCE),
					"should stand on the fence, at " + bird.position());
				bird.discard();
			});
		});
	}

	/** At night a songbird roosts in the tree and fluffs up (resting pose). */
	@GameTest(maxTicks = 700, padding = 48, skyAccess = true)
	public void songbirdRoosts(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			BirdTestRig.tree(helper, 4, 13, 4, 5);
			Songbird bird = BirdTestRig.wildSongbird(helper, 4, 22, -6);
			brain(bird).phaseOverride = RoutineClock.Phase.NIGHT;
			flight(bird).forceState(FlightMode.FLAP, 0.22, 0, 0);
			helper.succeedWhen(() -> {
				BlockPos below = BlockPos.containing(bird.getX(), bird.getY() - 0.3, bird.getZ());
				helper.assertTrue(bird.fabulousbirds$resting() && flight(bird).landed()
					&& PerchFinder.isPerchBlock(helper.getLevel().getBlockState(below)), "should rest on a perch: " + flight(bird).describe());
				bird.discard();
			});
		});
	}

	/** A spawned flock left to itself for a minute: nobody gets stuck, they spend time down, and they stay one flock. */
	@GameTest(maxTicks = 1300, padding = 48, skyAccess = true)
	public void freeRunningSongbirds(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			BirdTestRig.tree(helper, 2, 13, 2, 5);
			BirdTestRig.tree(helper, 7, 13, 6, 4);
			List<Songbird> birds = new ArrayList<>();
			int variant = 3;
			for (int i = 0; i < 5; i++) {
				Songbird b = BirdTestRig.wildSongbird(helper, 1 + i, 14, 4);
				b.setVariant(variant);
				brain(b).phaseOverride = RoutineClock.Phase.DAY;
				birds.add(b);
			}
			int[] stuck = new int[5];
			int[] worst = {0};
			int[] landed = {0};
			helper.onEachTick(() -> {
				for (int i = 0; i < 5; i++) {
					FlightMode m = flight(birds.get(i)).mode();
					stuck[i] = (m == FlightMode.STALL || m == FlightMode.STUMBLE || m == FlightMode.HOVER) ? stuck[i] + 1 : 0;
					worst[0] = Math.max(worst[0], stuck[i]);
					if (flight(birds.get(i)).landed()) {
						landed[0]++;
					}
				}
			});
			helper.runAfterDelay(1200, () -> {
				for (Songbird b : birds) {
					helper.assertTrue(b.isAlive(), "bird died");
				}
				helper.assertTrue(worst[0] < 100, "a bird was stuck stalling/hovering for " + worst[0] + " ticks");
				helper.assertTrue(landed[0] > 5 * 1200 * 0.15, "songbirds should spend time landed, samples " + landed[0]);
				birds.forEach(Songbird::discard);
				helper.succeed();
			});
		});
	}

	/** The climbing orbit: wide powered circles up to 45 blocks higher, without running out of stamina. */
	@GameTest(maxTicks = 1400, padding = 48, skyAccess = true)
	public void climbOrbitGoesHigh(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Songbird bird = BirdTestRig.songbird(helper, 4, 16, 4);
			BirdFlightControl f = flight(bird);
			double startY = bird.getY();
			Vec3 centre = bird.position().add(0, 0, 11);
			f.forceState(FlightMode.FLAP, 0.24, Math.PI / 2, 0);
			f.climbOrbit(TEST, centre, 11, true, startY + 45);
			double[] maxOut = {0};
			double[] minStamina = {1};
			helper.onEachTick(() -> {
				maxOut[0] = Math.max(maxOut[0], Math.hypot(bird.getX() - centre.x, bird.getZ() - centre.z));
				minStamina[0] = Math.min(minStamina[0], f.stamina());
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE && bird.getY() >= startY + 44, "still climbing: " + f.describe());
				helper.assertTrue(maxOut[0] < 11 + 10, "should circle, not wander off: strayed " + maxOut[0]);
				helper.assertTrue(minStamina[0] > 0.2, "the climb should not exhaust a songbird, stamina fell to " + minStamina[0]);
				bird.discard();
			});
		});
	}

	/** A sky flight (forced): up to 40+ blocks above the ground, and back down to land. */
	@GameTest(maxTicks = 4200, padding = 48, skyAccess = true)
	public void skyFlightGoesUpAndComesBack(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			var player = helper.makeMockServerPlayerInLevel(); // sky flights only happen with a player around
			Vec3 standAt = BirdTestRig.abs(helper, -10.5, 13, -10.5);
			player.snapTo(standAt.x, standAt.y, standAt.z, 0, 0);
			Songbird bird = BirdTestRig.wildSongbird(helper, 4, 13, 4);
			brain(bird).phaseOverride = RoutineClock.Phase.DAY;
			brain(bird).flockExcluded = true;
			brain(bird).nextForageCheck = Long.MAX_VALUE / 2; // keep it from feeding first
			brain(bird).idleCooldownUntil = 0;
			boolean[] opened = {false};
			com.example.fabulousbirds.FabulousBirdsConfig.SkyFlights sky = com.example.fabulousbirds.FabulousBirdsConfig.get().skyFlights;
			double chance = sky.chance;
			int roam = sky.roamRadius;
			sky.chance = 3.0; // every check starts one (test only)
			sky.roamRadius = 12; // stay over the test floor (further out the gametest world has hills, and the flight takes longer)
			double groundY = bird.getY();
			double[] peak = {0};
			boolean[] wentUp = {false};
			java.util.Set<Long> forced = new java.util.HashSet<>();
			helper.onEachTick(() -> {
				BirdTestRig.keepLoaded(helper, java.util.List.of(bird), forced); // it roams beyond the test's chunks
				player.snapTo(standAt.x, standAt.y, standAt.z, 0, 0);
				if (!opened[0] && !helper.getLevel().isRaining()) {
					// Once any leftover rain has faded: the window after a perch session, when flights start.
					opened[0] = true;
					brain(bird).idleCooldownUntil = helper.getLevel().getGameTime() + 200;
				}
				peak[0] = Math.max(peak[0], bird.getY() - groundY);
				if (bird.getY() - groundY > 38) {
					wentUp[0] = true;
					sky.chance = chance;
					sky.roamRadius = roam;
				}
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(wentUp[0], "should have climbed to 38+ blocks above the ground, peak " + peak[0] + ": " + flight(bird).describe());
				helper.assertTrue(flight(bird).landed(), "should have come back down and landed: " + flight(bird).describe());
				sky.chance = chance;
				sky.roamRadius = roam;
				bird.discard();
				BirdTestRig.unload(helper, forced);
			});
		});
	}

	/** On grass a songbird feeds: it hops about and pecks. */
	@GameTest(maxTicks = 900, padding = 48, skyAccess = true)
	public void songbirdHopsAndPecks(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			Songbird bird = BirdTestRig.wildSongbird(helper, 4, 13, 4);
			brain(bird).phaseOverride = RoutineClock.Phase.DAY;
			brain(bird).flockExcluded = true;
			brain(bird).nextSeedCheck = Long.MAX_VALUE; // neighbouring seed tests' seeds must not lure it away
			double groundY = helper.absoluteVec(new Vec3(0, 13, 0)).y;
			int[] hops = {0};
			int[] pecks = {0};
			boolean[] wasUp = {false};
			helper.onEachTick(() -> {
				boolean feeding = flight(bird).intentOwner() instanceof com.example.fabulousbirds.ai.goal.GroundForageGoal
					|| ((com.example.fabulousbirds.mixin.MobAccessor) bird).fabulousbirds$goalSelector().getAvailableGoals().stream()
						.anyMatch(g -> g.isRunning() && g.getGoal() instanceof com.example.fabulousbirds.ai.goal.GroundForageGoal);
				if (!feeding) {
					return;
				}
				boolean up = bird.getY() - groundY > 0.15 && bird.getY() - groundY < 1.2 && !flight(bird).airborne();
				if (up && !wasUp[0]) {
					hops[0]++;
				}
				wasUp[0] = up;
				if (bird.isPecking()) { // a run of quick pecks (drawn by the client, about one every 4-5 ticks)
					pecks[0]++;
				}
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(hops[0] >= 3, "should hop about while feeding, hops " + hops[0]);
				helper.assertTrue(pecks[0] >= 15, "should peck while feeding (3+ pecks' worth), ticks pecking " + pecks[0]);
				bird.discard();
			});
		});
	}

	/** Quiet nights: at night neither songbirds nor parrots make calls; by day they do. */
	@GameTest
	public void birdsAreQuietAtNight(final GameTestHelper helper) {
		Songbird songbird = BirdTestRig.songbird(helper, 2, 2, 2);
		net.minecraft.world.entity.animal.parrot.Parrot parrot = BirdTestRig.bird(helper, 4, 2, 4);
		brain(songbird).phaseOverride = RoutineClock.Phase.NIGHT;
		brain(parrot).phaseOverride = RoutineClock.Phase.NIGHT;
		for (int i = 0; i < 50; i++) {
			helper.assertTrue(songbird.getAmbientSound() == null, "a songbird should be silent at night");
			helper.assertTrue(parrot.getAmbientSound() == null, "a parrot should be silent at night");
		}
		brain(songbird).phaseOverride = RoutineClock.Phase.DAY;
		brain(parrot).phaseOverride = RoutineClock.Phase.DAY;
		helper.assertTrue(songbird.getAmbientSound() != null, "a songbird should call by day");
		helper.assertTrue(parrot.getAmbientSound() != null, "a parrot should call by day");
		songbird.discard();
		parrot.discard();
		helper.succeed();
	}
}
