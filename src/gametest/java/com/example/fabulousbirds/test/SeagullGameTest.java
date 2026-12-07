package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.abs;
import static com.example.fabulousbirds.test.BirdTestRig.brain;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.registry.ModEntities;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.PerchRegistry;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Seagulls: spawning and leaving at night, floating on the water, landing on it and taking off from it. */
public class SeagullGameTest {
	/** Natural spawning: by day on sand or shore rock under the open sky; not on grass, not at night. */
	@GameTest(padding = 48, skyAccess = true)
	public void seagullSpawnRules(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			helper.setBlock(4, 11, 4, Blocks.STONE); // sand falls
			helper.setBlock(4, 12, 4, Blocks.SAND);
			helper.setBlock(6, 12, 4, Blocks.GRASS_BLOCK);
			BlockPos sand = helper.absolutePos(new BlockPos(4, 13, 4));
			BlockPos grass = helper.absolutePos(new BlockPos(6, 13, 4));
			helper.startSequence()
				.thenExecute(() -> helper.setTime(6000))
				.thenIdle(3)
				.thenExecute(() -> {
					helper.assertTrue(spawns(helper, sand), "should spawn on sand by day (shore tag "
						+ helper.getLevel().getBlockState(sand.below()).is(com.example.fabulousbirds.BirdProfile.SHORE) + ", light "
						+ helper.getLevel().getRawBrightness(sand, 0) + ", sky " + helper.getLevel().canSeeSky(sand) + ", bright "
						+ helper.getLevel().isBrightOutside() + ")");
					helper.assertFalse(spawns(helper, grass), "should not spawn on grass");
				})
				.thenExecute(() -> helper.setTime(18000))
				.thenIdle(3)
				.thenExecute(() -> helper.assertFalse(spawns(helper, sand), "should not spawn at night"))
				.thenExecute(() -> helper.setTime(6000))
				.thenSucceed();
		});
	}

	private static boolean spawns(final GameTestHelper helper, final BlockPos pos) {
		return Seagull.checkSeagullSpawnRules(ModEntities.SEAGULL, helper.getLevel(), EntitySpawnReason.NATURAL, pos, helper.getLevel().getRandom());
	}

	/** At night a gull with no player near is gone; a named (persistent) one stays. */
	@GameTest(padding = 48, skyAccess = true, maxTicks = 100)
	public void seagullsLeaveAtNight(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			Seagull wild = ModEntities.SEAGULL.create(helper.getLevel(), EntitySpawnReason.NATURAL);
			Seagull named = ModEntities.SEAGULL.create(helper.getLevel(), EntitySpawnReason.NATURAL);
			Vec3 at = abs(helper, 5, 13, 5);
			wild.snapTo(at.x, at.y, at.z, 0, 0);
			named.snapTo(at.x + 2, at.y, at.z, 0, 0);
			named.setCustomName(net.minecraft.network.chat.Component.literal("Steven"));
			named.setPersistenceRequired();
			helper.getLevel().addFreshEntity(wild);
			helper.getLevel().addFreshEntity(named);
			brain(wild).phaseOverride = RoutineClock.Phase.NIGHT;
			brain(named).phaseOverride = RoutineClock.Phase.NIGHT;
			helper.startSequence().thenIdle(20).thenExecute(() -> {
				helper.assertTrue(wild.isRemoved(), "an ordinary gull should be gone at night");
				helper.assertFalse(named.isRemoved(), "a named gull should stay");
				named.discard();
			}).thenSucceed();
		});
	}

	/** A 12×12 pool, 4 deep (water y 12..15), with a stone rim; a sand bank along its east side at y 15. */
	static void pool(final GameTestHelper helper) {
		for (int x = -1; x <= 14; x++) {
			for (int z = -1; z <= 12; z++) {
				helper.setBlock(x, 11, z, Blocks.STONE);
				boolean rim = x == -1 || z == -1 || z == 12 || x >= 12;
				for (int y = 12; y <= 15; y++) {
					helper.setBlock(x, y, z, rim ? (x >= 12 ? Blocks.SAND : Blocks.STONE) : Blocks.WATER);
				}
			}
		}
	}

	/** Surface height of the pool (a source block with air above is 8/9 full). */
	static double surface(final GameTestHelper helper) {
		return helper.absolutePos(new BlockPos(0, 15, 0)).getY() + 8.0 / 9.0;
	}

	/** Dropped into the water, a gull floats at the surface (it doesn't sink, drown, or burst out of it). */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 260)
	public void seagullFloats(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			Seagull gull = BirdTestRig.seagull(helper, 5.5, 14.5, 5.5);
			helper.startSequence().thenIdle(200).thenExecute(() -> {
				BirdFlightControl f = flight(gull);
				double y = gull.getY();
				helper.assertTrue(f.mode() == FlightMode.SWIM, "should be swimming: " + f.describe());
				helper.assertTrue(f.afloat(), "should float at the surface, y " + y + " surface " + surface(helper));
				helper.assertTrue(Math.abs(y - (surface(helper) - 0.25)) < 0.15, "float height: y " + y + " surface " + surface(helper));
				helper.assertTrue(f.landed(), "floating counts as landed (goals can idle there)");
				gull.discard();
			}).thenSucceed();
		});
	}

	/** Told to land on the water from the air, the gull comes down onto it and floats there. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 400)
	public void seagullLandsOnWater(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			Seagull gull = BirdTestRig.seagull(helper, -6, 24, -6);
			BirdFlightControl f = flight(gull);
			f.forceState(FlightMode.FLAP, 0.22, BirdTestRig.heading(gull.position(), abs(helper, 6, 16, 6)), 0);
			Vec3 spot = Spots.waterSurface(helper.getLevel(), abs(helper, 6.5, 0, 6.5).x, abs(helper, 6.5, 0, 6.5).z);
			helper.assertTrue(spot != null, "the pool should be open water");
			f.landAt(TEST, spot, Urgency.CALM);
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE, "landing not done yet: " + f.describe());
				helper.assertTrue(f.afloat(), "should be floating: " + f.describe());
				helper.assertTrue(gull.position().distanceTo(spot) < 1.5, "should be near the spot");
				gull.discard();
			});
		});
	}

	/** Floating, then told to fly somewhere: a run over the water, then it climbs away. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 300)
	public void seagullTakesOffFromWater(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			Seagull gull = BirdTestRig.seagull(helper, 3.5, 14.5, 3.5);
			BirdFlightControl f = flight(gull);
			Vec3 to = abs(helper, 8, 26, 20);
			boolean[] ran = {false};
			helper.startSequence().thenIdle(30).thenExecute(() -> f.flyTo(TEST, to, Urgency.NORMAL)).thenExecute(() -> helper.onEachTick(() -> {
				if (f.mode() == FlightMode.TAKEOFF && gull.isInWater()) {
					ran[0] = true;
				}
			}));
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE, "not there yet: " + f.describe());
				helper.assertTrue(ran[0], "should have run over the water to take off");
				gull.discard();
			});
		});
	}

	/** Floating next to the sand bank, told to land on it: it climbs out (a hop), not a full take-off. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 200)
	public void seagullHopsOutOntoTheShore(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			Seagull gull = BirdTestRig.seagull(helper, 11.3, 14.5, 5.5);
			BirdFlightControl f = flight(gull);
			Vec3 bank = abs(helper, 12.5, 16, 5.5);
			boolean[] tookOff = {false};
			helper.startSequence().thenIdle(30).thenExecute(() -> f.landAt(TEST, bank, Urgency.CALM)).thenExecute(() -> helper.onEachTick(() -> {
				if (f.mode() == FlightMode.TAKEOFF || f.mode() == FlightMode.FLAP) {
					tookOff[0] = true;
				}
			}));
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE, "not out yet: " + f.describe());
				helper.assertTrue(gull.onGround() && !gull.isInWater(), "should stand on the bank");
				helper.assertFalse(tookOff[0], "should hop out, not take off");
				gull.discard();
			});
		});
	}

	/** Standing on the sand bank, told to land 5 blocks along it: it walks there, it doesn't hop or fly. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 200)
	public void seagullWalksAcrossTheBeach(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			Seagull gull = BirdTestRig.seagull(helper, 13.5, 16, 0.5);
			BirdFlightControl f = flight(gull);
			Vec3 spot = abs(helper, 13.5, 16, 5.5);
			FlightMode[] left = {null};
			helper.startSequence().thenIdle(20).thenExecute(() -> f.landAt(TEST, spot, Urgency.CALM)).thenExecute(() -> helper.onEachTick(() -> {
				if (f.mode() != FlightMode.GROUNDED && left[0] == null) {
					left[0] = f.mode();
				}
			}));
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.DONE, "not there yet: " + f.describe());
				helper.assertTrue(left[0] == null, "should walk all the way, but went " + left[0]);
				helper.assertTrue(gull.position().distanceTo(spot) < 0.7, "should stand on the spot");
				gull.discard();
			});
		});
	}

	/**
	 * Gulls perch like gulls: a post on the beach beats the sand and the rocks, and they never pick the leaves of a tree,
	 * however high (a tree bird would take the treetop).
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 100)
	public void seagullPrefersPostsToTrees(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			helper.setBlock(13, 16, 3, Blocks.OAK_FENCE); // a post on the beach
			helper.setBlock(13, 15, 6, Blocks.STONE); // a rock in the sand
			for (int y = 16; y <= 19; y++) {
				helper.setBlock(14, y, 11, Blocks.OAK_LOG); // a small tree at the back of the beach
			}
			helper.setBlock(14, 20, 11, Blocks.OAK_LEAVES);
			helper.setBlock(13, 19, 11, Blocks.OAK_LEAVES);
			Seagull gull = BirdTestRig.seagull(helper, 13.5, 16, 8.5);
			helper.assertFalse(PerchFinder.isPerchBlock(gull, Blocks.OAK_LEAVES.defaultBlockState()), "leaves are no perch for a gull");
			helper.assertTrue(PerchFinder.isPerchBlock(gull, Blocks.OAK_FENCE.defaultBlockState()), "a post is");
			helper.startSequence().thenIdle(5).thenExecute(() -> {
				BlockPos post = helper.absolutePos(new BlockPos(13, 16, 3));
				int posts = 0;
				int runs = 40;
				for (int i = 0; i < runs; i++) {
					PerchFinder.Perch perch = PerchFinder.find(gull, gull.position(), 10, 6, PerchFinder.Kind.PERCH, gull.position(), false,
						new PerchRegistry());
					helper.assertTrue(perch != null, "should find somewhere to sit");
					helper.assertFalse(helper.getLevel().getBlockState(perch.block()).is(BlockTags.LEAVES), "picked the leaves at " + perch.block());
					if (perch.block().equals(post)) {
						posts++;
					}
				}
				helper.assertTrue(posts > runs / 2, "should mostly pick the post, picked it " + posts + " of " + runs);
				gull.discard();
			}).thenSucceed();
		});
	}

	/** An open beach of sand at y 12 (stand at 13), {@code size} blocks square from 0,0. */
	private static void beach(final GameTestHelper helper, final int size) {
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				helper.setBlock(x, 11, z, Blocks.SANDSTONE);
				helper.setBlock(x, 12, z, Blocks.SAND);
			}
		}
	}

	/**
	 * A lone post 12 blocks off across open sand: a gull looking for somewhere to land picks it nearly every time. It
	 * used to miss it most of the time (random samples rarely hit one column, and the post counted for little more than
	 * the sand right next to the gull).
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 100)
	public void seagullFindsALonePostAcrossTheBeach(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			beach(helper, 28);
			helper.setBlock(24, 13, 14, Blocks.OAK_FENCE);
			Seagull gull = BirdTestRig.seagull(helper, 12.5, 13, 14.5);
			helper.startSequence().thenIdle(5).thenExecute(() -> {
				BlockPos post = helper.absolutePos(new BlockPos(24, 13, 14));
				int posts = 0;
				int runs = 20;
				for (int i = 0; i < runs; i++) {
					// As ShoreFlightGoal and PerchGoal look for a gull's landing spot.
					PerchFinder.Perch perch = PerchFinder.find(gull, gull.position(), 14, 16, PerchFinder.Kind.PERCH, gull.position(), false,
						new PerchRegistry(), 2);
					if (perch != null && perch.block().equals(post)) {
						posts++;
					}
				}
				helper.assertTrue(posts >= runs - 2, "should nearly always pick the post, picked it " + posts + " of " + runs);
				gull.discard();
			}).thenSucceed();
		});
	}

	/**
	 * Gulls loaf about: three gulls on fence posts, with a player around and water nearby, none leaves its post in 35
	 * seconds. They used to rest 10-60 s, wander off the post on foot, and be pulled away to fish mid-rest. (A rest on a
	 * post lasts at least 37.5 s, so a longer check here fails now and then, whenever a gull rolls one of the shortest.)
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 1000)
	public void seagullsSitOnTheirPostsForAWhile(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			beach(helper, 24);
			for (int x = 0; x < 24; x++) {
				for (int z = 0; z < 8; z++) {
					helper.setBlock(x, 12, z, Blocks.WATER);
					helper.setBlock(x, 11, z, Blocks.WATER);
				}
			}
			int[] xs = {6, 12, 18};
			java.util.List<Seagull> gulls = new java.util.ArrayList<>();
			for (int x : xs) {
				helper.setBlock(x, 13, 14, Blocks.OAK_FENCE);
				Seagull gull = BirdTestRig.wildSeagull(helper, x + 0.5, 14.05, 14.5);
				BirdTestRig.brain(gull).phaseOverride = com.example.fabulousbirds.world.RoutineClock.Phase.DAY;
				// No flocking: a follower leaves with its leader, and gulls of tests running next door would join in.
				BirdTestRig.brain(gull).flockExcluded = true;
				gulls.add(gull);
			}
			var watcher = helper.makeMockServerPlayerInLevel();
			Vec3 w = abs(helper, 12, 13, 23);
			watcher.snapTo(w.x, w.y, w.z, 0, 0);
			int[] t = {0};
			helper.onEachTick(() -> {
				t[0]++;
				if (t[0] < 20) {
					return;
				}
				for (int i = 0; i < gulls.size(); i++) {
					Seagull g = gulls.get(i);
					BlockPos post = helper.absolutePos(new BlockPos(xs[i], 13, 14));
					if (!(g.blockPosition().below().equals(post) && flight(g).landed())) {
						StringBuilder goals = new StringBuilder();
						((com.example.fabulousbirds.mixin.MobAccessor) g).fabulousbirds$goalSelector().getAvailableGoals().forEach(wg -> {
							if (wg.isRunning()) {
								goals.append(wg.getGoal().getClass().getSimpleName()).append(' ');
							}
						});
						StringBuilder all = new StringBuilder();
						for (Seagull o : gulls) {
							all.append("\n  ").append(o.getId()).append(BirdTestRig.brain(o).isFollower(o) ? " follower" : " leader/alone").append(" running");
							((com.example.fabulousbirds.mixin.MobAccessor) o).fabulousbirds$goalSelector().getAvailableGoals().forEach(wg -> {
								if (wg.isRunning()) {
									all.append(' ').append(wg.getGoal().getClass().getSimpleName());
								}
							});
							all.append(" cooldown ").append(BirdTestRig.brain(o).idleCooldownUntil - helper.getLevel().getGameTime());
						}
						helper.fail("gull " + i + " left its post on tick " + t[0] + ", is at " + helper.relativeVec(g.position()) + " running "
							+ goals + ": " + flight(g).describe() + all);
					}
				}
				if (t[0] < 700) {
					return;
				}
				gulls.forEach(Seagull::discard);
				watcher.discard();
				helper.succeed();
			});
		});
	}

	/** No resting pose on the water, and none in the air: a resting gull that takes off is no longer resting. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 200)
	public void seagullRestsOnlyOnLand(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			Seagull swimmer = BirdTestRig.seagull(helper, 5.5, 14.5, 5.5);
			Seagull sitter = BirdTestRig.seagull(helper, 13.5, 16, 0.5);
			helper.startSequence().thenIdle(30).thenExecute(() -> {
				com.example.fabulousbirds.Birds.setResting(swimmer, true);
				com.example.fabulousbirds.Birds.setResting(sitter, true);
				helper.assertFalse(com.example.fabulousbirds.Birds.resting(swimmer), "a gull on the water should not rest");
				helper.assertTrue(com.example.fabulousbirds.Birds.resting(sitter), "a gull on the sand may rest");
				flight(sitter).flyTo(TEST, abs(helper, 6, 26, 6), Urgency.NORMAL);
			}).thenWaitUntil(() -> helper.assertTrue(flight(sitter).airborne(), "should be flying: " + flight(sitter).describe()))
				.thenExecute(() -> {
					helper.assertFalse(com.example.fabulousbirds.Birds.resting(sitter), "a flying gull should not be resting");
					swimmer.discard();
					sitter.discard();
				}).thenSucceed();
		});
	}

	/** A gull that runs only the fishing goal (a mock player nearby: birds far from players mostly idle). */
	static Seagull fishingGull(final GameTestHelper helper, final double x, final double y, final double z) {
		Seagull gull = BirdTestRig.seagull(helper, x, y, z);
		var goals = ((com.example.fabulousbirds.mixin.MobAccessor) gull).fabulousbirds$goalSelector();
		goals.addGoal(4, new com.example.fabulousbirds.ai.goal.FishingGoal(gull));
		brain(gull).testHarness = false;
		brain(gull).phaseOverride = RoutineClock.Phase.DAY;
		gull.setHome(gull.blockPosition());
		return gull;
	}

	static net.minecraft.world.entity.animal.fish.Cod cod(final GameTestHelper helper, final double x, final double y, final double z) {
		var cod = helper.spawn(net.minecraft.world.entity.EntityTypes.COD, new Vec3(x, y, z));
		cod.setNoAi(true);
		return cod;
	}

	/** A cod 3 blocks down in the pool: the gull circles, dives, comes up with it, and eats it. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 2000)
	public void seagullCatchesAndEatsAFish(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			var watcher = helper.makeMockServerPlayerInLevel();
			watcher.snapTo(abs(helper, 13, 16, 13));
			var cod = cod(helper, 6.5, 12.6, 6.5);
			Seagull gull = fishingGull(helper, 13.5, 16, 5.5);
			boolean[] held = {false};
			boolean[] dove = {false};
			Vec3[] diveFrom = {null};
			Vec3[] diveTo = {null};
			helper.onEachTick(() -> {
				// A gull goes fishing in the moment after a rest, and a start that found no open water waits 1-2.5 min for
				// the next try; don't wait that long in a test: every 40 ticks its rest has just ended.
				long now = helper.getLevel().getGameTime();
				if (!dove[0] && gull.nextFishingCheck > now + 40) {
					gull.nextFishingCheck = now + 40;
				}
				if (!dove[0] && now % 40 == 0 && flight(gull).landed()) {
					BirdTestRig.brain(gull).idleCooldownUntil = now + 20;
				}
				held[0] |= gull.heldItem().is(net.minecraft.world.item.Items.COD);
				FlightMode mode = flight(gull).mode();
				if (mode == FlightMode.DIVE && diveFrom[0] == null) {
					diveFrom[0] = gull.position();
				}
				if (mode == FlightMode.PLUNGE && !dove[0]) {
					diveTo[0] = gull.position();
				}
				dove[0] |= mode == FlightMode.PLUNGE;
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(dove[0], "should have dived: " + flight(gull).describe());
				// The dive is a steep line: from where it tipped over to where it hit the water.
				Vec3 d = diveTo[0].subtract(diveFrom[0]);
				double angle = Math.toDegrees(Math.atan2(-d.y, d.horizontalDistance()));
				helper.assertTrue(angle > 60, "the dive should be steep, was " + Math.round(angle) + "°");
				helper.assertTrue(cod.isRemoved(), "the cod should be caught");
				helper.assertTrue(held[0], "should have come up with the cod in its beak");
				helper.assertFalse(gull.holdsSomething(), "should have eaten it");
				helper.assertTrue(gull.mealCooldownUntil > helper.getLevel().getGameTime(), "should be full now");
				System.out.println("[fabulousbirds seagull] caught and ate a cod after " + helper.getTick() + " ticks; dive "
					+ String.format(java.util.Locale.ROOT, "%.1f down over %.1f across, %d°", -d.y, d.horizontalDistance(), Math.round(angle)));
				gull.discard();
				watcher.discard();
			});
		});
	}

	/** Prey is only spotted near the surface (max_fish_depth) with open water above it. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 100)
	public void fishVisibleFromAbove(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			pool(helper);
			helper.setBlock(9, 14, 9, Blocks.STONE); // a ledge over one fish
			var open = cod(helper, 3.5, 12.2, 3.5);
			var covered = cod(helper, 9.5, 12.2, 9.5);
			helper.startSequence().thenIdle(5).thenExecute(() -> {
				helper.assertTrue(com.example.fabulousbirds.ai.goal.FishingGoal.visibleFromAbove(open, 8), "open cod 3.7 down is in reach");
				helper.assertFalse(com.example.fabulousbirds.ai.goal.FishingGoal.visibleFromAbove(open, 2), "too deep for max depth 2");
				helper.assertFalse(com.example.fabulousbirds.ai.goal.FishingGoal.visibleFromAbove(covered, 8), "the ledge hides the other one");
				open.discard();
				covered.discard();
			}).thenSucceed();
		});
	}

	/** Hit while holding its catch, the gull lets go of it: the cod falls as an item. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 100)
	public void seagullDropsItsCatchWhenHit(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			Seagull gull = BirdTestRig.seagull(helper, 5.5, 13, 5.5);
			gull.hold(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COD));
			helper.startSequence().thenIdle(5).thenExecute(() -> {
				gull.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1.0F);
			}).thenIdle(5).thenExecute(() -> {
				helper.assertFalse(gull.holdsSomething(), "the beak should be empty");
				var items = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, gull.getBoundingBox().inflate(3),
					e -> e.getItem().is(net.minecraft.world.item.Items.COD));
				helper.assertValueEqual(items.size(), 1, "dropped cod items");
				items.forEach(net.minecraft.world.entity.Entity::discard);
				gull.discard();
			}).thenSucceed();
		});
	}

	/** A gull that runs only the given goal. */
	static Seagull gullWith(final GameTestHelper helper, final double x, final double y, final double z,
		final java.util.function.Function<Seagull, net.minecraft.world.entity.ai.goal.Goal> goal) {
		Seagull gull = BirdTestRig.seagull(helper, x, y, z);
		((com.example.fabulousbirds.mixin.MobAccessor) gull).fabulousbirds$goalSelector().addGoal(2, goal.apply(gull));
		brain(gull).testHarness = false;
		brain(gull).phaseOverride = RoutineClock.Phase.DAY;
		gull.setHome(gull.blockPosition());
		return gull;
	}

	/**
	 * A mock player in the level. The helper's own mock player always counts as creative, so for survival this builds one
	 * the same way (a server player on an embedded connection), just without that.
	 */
	static net.minecraft.server.level.ServerPlayer player(final GameTestHelper helper, final double x, final double y, final double z,
		final net.minecraft.world.level.GameType mode, final net.minecraft.world.item.ItemStack inHand) {
		net.minecraft.server.level.ServerPlayer player;
		if (mode == net.minecraft.world.level.GameType.CREATIVE) {
			player = helper.makeMockServerPlayerInLevel();
		} else {
			var server = helper.getLevel().getServer();
			var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-gull-victim");
			var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
			player = new net.minecraft.server.level.ServerPlayer(server, helper.getLevel(), profile, cookie.clientInformation()) {
				@Override
				public boolean isSpectator() {
					return false;
				}

				@Override
				public boolean isCreative() {
					return false;
				}
			};
			var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
			new io.netty.channel.embedded.EmbeddedChannel(connection);
			server.getPlayerList().placeNewPlayer(connection, player, cookie);
		}
		player.snapTo(abs(helper, x, y, z));
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, inHand);
		return player;
	}

	/** A survival player holding bread: a gull swoops in, takes one, makes off with it and eats it; then it leaves them be. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 2000) // when the gull goes for the bread is random
	public void seagullStealsFood(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			var player = player(helper, 4.5, 13, 4.5, net.minecraft.world.level.GameType.SURVIVAL,
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 5));
			Seagull gull = gullWith(helper, 14.5, 13, 12.5, com.example.fabulousbirds.ai.goal.StealFoodGoal::new);
			boolean[] held = {false};
			long[] stoleAt = {-1};
			helper.onEachTick(() -> {
				if (gull.heldItem().is(net.minecraft.world.item.Items.BREAD) && !held[0]) {
					held[0] = true;
					stoleAt[0] = helper.getTick();
				}
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(held[0], "should have snatched the bread: " + flight(gull).describe());
				helper.assertValueEqual(player.getMainHandItem().getCount(), 4, "bread left");
				helper.assertFalse(gull.holdsSomething(), "should have eaten it");
				helper.assertTrue(helper.getTick() > stoleAt[0] + 200, "and then leave the player alone for a while");
				helper.assertValueEqual(player.getMainHandItem().getCount(), 4, "bread left after the cooldown wait");
				System.out.println("[fabulousbirds seagull] stole bread after " + stoleAt[0] + " ticks");
				gull.discard();
				player.discard();
			});
		});
	}

	/** Golden apples are safe, and so are creative players. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 700)
	public void seagullLeavesSomeFoodAlone(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			var golden = player(helper, 2.5, 13, 2.5, net.minecraft.world.level.GameType.SURVIVAL,
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 3));
			var creative = player(helper, 14.5, 13, 14.5, net.minecraft.world.level.GameType.CREATIVE,
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 3));
			Seagull gull = gullWith(helper, 8.5, 13, 8.5, com.example.fabulousbirds.ai.goal.StealFoodGoal::new);
			helper.runAtTickTime(650, () -> {
				helper.assertValueEqual(golden.getMainHandItem().getCount(), 3, "golden apples");
				helper.assertValueEqual(creative.getMainHandItem().getCount(), 3, "the creative player's bread");
				helper.assertFalse(gull.holdsSomething(), "the gull took nothing");
				gull.discard();
				golden.discard();
				creative.discard();
				helper.succeed();
			});
		});
	}

	/** A sand floor (on stone) with, optionally, a chest buried under the sand at x 13, z 5. */
	static BlockPos beachWithChest(final GameTestHelper helper, final boolean chest, final boolean unopened) {
		BirdTestRig.floor(helper, 11, 18);
		for (int x = 0; x < 18; x++) {
			for (int z = 0; z < 18; z++) {
				helper.setBlock(x, 12, z, Blocks.SAND);
			}
		}
		BlockPos rel = new BlockPos(13, 11, 5);
		if (chest) {
			helper.setBlock(rel, Blocks.CHEST);
			if (unopened && helper.getBlockEntity(rel, net.minecraft.world.level.block.entity.ChestBlockEntity.class) instanceof
				net.minecraft.world.level.block.entity.ChestBlockEntity c) {
				c.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.BURIED_TREASURE);
			}
		}
		return helper.absolutePos(rel);
	}

	static void throwFish(final GameTestHelper helper, final net.minecraft.world.entity.player.Player thrower, final double x, final double z) {
		Vec3 at = abs(helper, x, 13.2, z);
		var item = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), at.x, at.y, at.z,
			new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COOKED_COD));
		item.setThrower(thrower);
		helper.getLevel().addFreshEntity(item);
	}

	/** A cod thrown to a gull with buried treasure 10 blocks off: it takes the fish, then pecks at the sand over the chest. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 1000)
	public void seagullShowsBuriedTreasure(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BlockPos chest = beachWithChest(helper, true, true);
			var player = player(helper, 1.5, 13, 1.5, net.minecraft.world.level.GameType.SURVIVAL, net.minecraft.world.item.ItemStack.EMPTY);
			Seagull gull = gullWith(helper, 3.5, 13, 5.5, OfferingGoalFactory::make);
			throwFish(helper, player, 5.5, 5.5);
			helper.succeedWhen(() -> {
				double dh = Math.hypot(gull.getX() - (chest.getX() + 0.5), gull.getZ() - (chest.getZ() + 0.5));
				helper.assertTrue(gull.isPecking() && dh < 1.0, "should peck over the chest (" + String.format("%.1f", dh) + " off): "
					+ flight(gull).describe());
				helper.assertTrue(gull.mealCooldownUntil > helper.getLevel().getGameTime(), "should have eaten the cod");
				System.out.println("[fabulousbirds seagull] pecking over the treasure after " + helper.getTick() + " ticks");
				gull.discard();
				player.discard();
			});
		});
	}

	/** No treasure (or only an opened chest): the gull eats the fish and never pecks about. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 500)
	public void seagullEatsAnOfferingWithoutTreasure(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			beachWithChest(helper, true, false);
			var player = player(helper, 1.5, 13, 1.5, net.minecraft.world.level.GameType.SURVIVAL, net.minecraft.world.item.ItemStack.EMPTY);
			Seagull gull = gullWith(helper, 3.5, 13, 5.5, OfferingGoalFactory::make);
			throwFish(helper, player, 5.5, 5.5);
			boolean[] pecked = {false};
			helper.onEachTick(() -> pecked[0] |= gull.isPecking());
			helper.runAtTickTime(450, () -> {
				helper.assertTrue(gull.mealCooldownUntil > helper.getLevel().getGameTime(), "should have eaten the cod");
				helper.assertFalse(pecked[0], "nothing to show: no pecking");
				helper.assertTrue(gull.stealCooldownUntil > helper.getLevel().getGameTime(), "leaves the giver's food alone for a while");
				gull.discard();
				player.discard();
				helper.succeed();
			});
		});
	}

	private static final class OfferingGoalFactory {
		static net.minecraft.world.entity.ai.goal.Goal make(final Seagull gull) {
			return new com.example.fabulousbirds.ai.goal.OfferingGoal(gull);
		}
	}
}
