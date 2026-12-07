package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.abs;
import static com.example.fabulousbirds.test.BirdTestRig.bird;
import static com.example.fabulousbirds.test.BirdTestRig.brain;
import static com.example.fabulousbirds.test.BirdTestRig.flight;
import static com.example.fabulousbirds.test.BirdTestRig.wildBird;

import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** The goals, running for real: perching, flocking, the alarm wave, roosting, soaring, tamed behaviour. */
public class FlockRoutineGameTest {
	private static void day(final Parrot... birds) {
		for (Parrot p : birds) {
			brain(p).phaseOverride = RoutineClock.Phase.DAY;
		}
	}

	/** Three birds, three fence posts: each perches on a post, and two birds never share one (perch claims). */
	@GameTest(maxTicks = 600, padding = 48, skyAccess = true)
	public void perchSpacing(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			for (int i = 0; i < 3; i++) {
				helper.setBlock(1 + 3 * i, 13, 4, Blocks.OAK_FENCE);
				helper.setBlock(1 + 3 * i, 14, 4, Blocks.OAK_FENCE);
			}
			List<Parrot> birds = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				Parrot p = wildBird(helper, 2 + 2 * i, 20, -4);
				day(p);
				brain(p).flockExcluded = true; // solo birds: this checks the perch claims, not flocking
				flight(p).forceState(FlightMode.FLAP, 0.24, 0, 0);
				birds.add(p);
			}
			boolean[] reached = new boolean[3];
			helper.onEachTick(() -> {
				Set<BlockPos> used = new HashSet<>();
				for (int i = 0; i < 3; i++) {
					Parrot p = birds.get(i);
					if (!flight(p).landed()) {
						continue;
					}
					BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.6, p.getZ());
					if (helper.getLevel().getBlockState(below).is(Blocks.OAK_FENCE)) {
						reached[i] = true;
						helper.assertTrue(used.add(below), "two birds share a post at " + below);
					}
				}
			});
			helper.succeedWhen(() -> {
				for (int i = 0; i < 3; i++) {
					helper.assertTrue(reached[i], "bird " + i + " has not perched on a post yet: " + flight(birds.get(i)).describe());
				}
				birds.forEach(Parrot::discard);
			});
		});
	}

	/** Hurting one perched bird sends a take-off wave down the row, ordered by distance. */
	@GameTest(maxTicks = 200, padding = 48, skyAccess = true)
	public void startlePropagates(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 8);
			List<Parrot> birds = new ArrayList<>();
			int[] xs = {1, 3, 5, 6, 7};
			for (int i = 0; i < 5; i++) {
				helper.setBlock(xs[i], 13, 1, Blocks.OAK_FENCE);
				Parrot p = wildBird(helper, xs[i] + 0.5, 14.1, 1.5); // just above the post top (birds stand at 14.0)
				day(p);
				// perch idle starts at once (200+ ticks), so they sit tight until startled
				birds.add(p);
			}
			long[] takeoff = new long[5];
			int[] t = {0};
			helper.onEachTick(() -> {
				t[0]++;
				if (t[0] == 30) {
					Parrot first = birds.get(0);
					first.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 0.5F);
				}
				for (int i = 0; i < 5; i++) {
					// the moment the escape starts (idle branch-hops are not take-offs)
					if (takeoff[i] == 0 && t[0] > 30 && flight(birds.get(i)).intentOwner() instanceof com.example.fabulousbirds.ai.goal.BirdPanicGoal) {
						takeoff[i] = t[0];
					}
				}
			});
			helper.succeedWhen(() -> {
				for (int i = 0; i < 5; i++) {
					helper.assertTrue(takeoff[i] > 0, "bird " + i + " did not take off");
				}
				for (int i = 1; i < 5; i++) {
					// birds 1 block apart are alarmed ~1.2 ticks apart; goals start every other tick, so allow 2 ticks of jitter
					helper.assertTrue(takeoff[i] >= takeoff[i - 1] - 2, "take-off wave out of order: " + java.util.Arrays.toString(takeoff));
				}
				helper.assertTrue(takeoff[4] - takeoff[0] >= 4, "the alarm should spread over time: " + java.util.Arrays.toString(takeoff));
				birds.forEach(Parrot::discard);
			});
		});
	}

	/**
	 * A follower's little hop to the next fence post stays its own hop: the flock goal used to take over any follower
	 * in the air while the leader sat, and sent it off on a flight to land near the leader instead.
	 */
	@GameTest(maxTicks = 300, padding = 48, skyAccess = true)
	public void followerHopIsNotTakenOver(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 10);
			for (int x : new int[] {0, 2, 4, 6}) {
				helper.setBlock(x, 13, 2, Blocks.OAK_FENCE);
			}
			Parrot a = wildBird(helper, 2.5, 14.0, 2.5);
			Parrot b = wildBird(helper, 4.5, 14.0, 2.5);
			day(a, b);
			for (Parrot p : List.of(a, b)) {
				// only the flock goal: nothing else moves them
				((com.example.fabulousbirds.mixin.MobAccessor) p).fabulousbirds$goalSelector()
					.removeAllGoals(g -> !(g instanceof com.example.fabulousbirds.ai.goal.FlockGoal));
			}
			Parrot[] follower = {null};
			boolean[] takenOver = {false};
			Vec3[] post = {null};
			helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(brain(a).isFollower(a) || brain(b).isFollower(b), "no flock yet"))
				.thenExecute(() -> {
					follower[0] = brain(a).isFollower(a) ? a : b;
					// a hop to the free post next to the follower (away from the leader)
					int x = follower[0] == a ? 0 : 6;
					post[0] = com.example.fabulousbirds.world.Spots.topOf(helper.getLevel(), helper.absolutePos(new BlockPos(x, 13, 2)));
					flight(follower[0]).landAt(TEST, post[0], Urgency.CALM);
					helper.onEachTick(() -> {
						if (flight(follower[0]).status(TEST) == IntentStatus.ACTIVE && flight(follower[0]).intentOwner() != TEST) {
							takenOver[0] = true;
						}
					});
				})
				.thenWaitUntil(() -> {
					helper.assertFalse(takenOver[0], "the flock goal took over the hop: " + flight(follower[0]).describe());
					helper.assertTrue(flight(follower[0]).status(TEST) == IntentStatus.DONE, "hop not done: " + flight(follower[0]).describe());
					helper.assertTrue(follower[0].position().distanceTo(post[0]) < 0.5, "should be on the free post, at " + follower[0].position());
				})
				.thenExecute(() -> {
					a.discard();
					b.discard();
				}).thenSucceed();
		});
	}

	/** At night a bird flies into the tree, sits down on a perch and stays there. */
	@GameTest(maxTicks = 700, padding = 48, skyAccess = true)
	public void roostsAtNight(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			BirdTestRig.tree(helper, 4, 13, 4, 5);
			Parrot p = wildBird(helper, 4, 22, -6);
			brain(p).phaseOverride = RoutineClock.Phase.NIGHT;
			flight(p).forceState(FlightMode.FLAP, 0.22, 0, 0);
			int[] seatedTicks = {0};
			helper.onEachTick(() -> {
				BlockPos below = BlockPos.containing(p.getX(), p.getY() - 0.3, p.getZ());
				boolean onPerch = PerchFinder.isPerchBlock(helper.getLevel().getBlockState(below));
				seatedTicks[0] = p.isInSittingPose() && flight(p).landed() && onPerch ? seatedTicks[0] + 1 : 0;
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(seatedTicks[0] >= 100, "bird should roost (sit on a perch) for 100 ticks, now " + seatedTicks[0] + ": "
					+ flight(p).describe());
				p.discard();
			});
		});
	}

	/** Thermal soaring: circling, gliding (barely flapping), and gaining height. */
	@GameTest(maxTicks = 500, padding = 48, skyAccess = true)
	public void soaringClimbs(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot p = bird(helper, 4, 26, 4);
			BirdFlightControl f = flight(p);
			Vec3 centre = abs(helper, 4, 26, 11);
			f.forceState(FlightMode.GLIDE, 0.22, Math.PI / 2, 0);
			double startY = p.getY();
			f.orbit(TEST, centre, 7, true, true, startY + 30);
			int[] flapping = {0};
			double[] maxOut = {0};
			int[] n = {0};
			helper.onEachTick(() -> {
				n[0]++;
				if (f.mode().flapping()) {
					flapping[0]++;
				}
				maxOut[0] = Math.max(maxOut[0], Math.hypot(p.getX() - centre.x, p.getZ() - centre.z));
			});
			helper.runAfterDelay(400, () -> {
				double gain = p.getY() - startY;
				helper.assertTrue(gain >= 6, "soaring should gain >= 6 blocks in 400 ticks, gained " + gain);
				helper.assertTrue(maxOut[0] <= 2 * 7 + 3, "should circle the thermal, strayed " + maxOut[0]);
				helper.assertTrue(flapping[0] <= n[0] * 0.3, "soaring should be mostly gliding, flapped " + flapping[0] + "/" + n[0]);
				p.discard();
				helper.succeed();
			});
		});
	}

	/** A leader circles; five followers keep together (cohesion), apart (separation) and aligned. */
	@GameTest(maxTicks = 500, padding = 48, skyAccess = true)
	public void flockCohesion(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Parrot leader = bird(helper, 4, 28, 4);
			brain(leader).flockExcluded = false;
			brain(leader).setBoldness(1.0F);
			Vec3 centre = abs(helper, 4, 28, 14);
			flight(leader).forceState(FlightMode.FLAP, 0.22, 0, 0);
			flight(leader).orbit(TEST, centre, 10, true, false, 0);
			List<Parrot> all = new ArrayList<>();
			all.add(leader);
			for (int i = 0; i < 5; i++) {
				Parrot p = wildBird(helper, 2 + i, 27 + (i % 2), 1 + (i % 3));
				day(p);
				brain(p).setBoldness(0.1F * i);
				flight(p).forceState(FlightMode.FLAP, 0.22, 0, 0);
				all.add(p);
			}
			int[] t = {0};
			int[] pairs = {0};
			int[] tooClose = {0};
			double[] maxSpread = {0};
			double[] alignSum = {0};
			int[] alignN = {0};
			helper.onEachTick(() -> {
				if (++t[0] < 80) {
					return; // let the flock form
				}
				Vec3 c = Vec3.ZERO;
				for (Parrot p : all) {
					c = c.add(p.position());
				}
				c = c.scale(1.0 / all.size());
				Vec3 lv = new Vec3(flight(leader).state.vx, 0, flight(leader).state.vz).normalize();
				for (int i = 0; i < all.size(); i++) {
					Parrot a = all.get(i);
					maxSpread[0] = Math.max(maxSpread[0], a.position().distanceTo(c));
					if (i > 0 && flight(a).airborne()) {
						Vec3 v = new Vec3(flight(a).state.vx, 0, flight(a).state.vz);
						if (v.lengthSqr() > 1.0E-4) {
							alignSum[0] += v.normalize().dot(lv);
							alignN[0]++;
						}
					}
					for (int j = i + 1; j < all.size(); j++) {
						pairs[0]++;
						if (a.distanceTo(all.get(j)) < 0.6) {
							tooClose[0]++;
						}
					}
				}
			});
			helper.runAfterDelay(380, () -> {
				helper.assertTrue(brain(all.get(1)).flock != null && brain(all.get(1)).flock.leader() == leader, "followers should be in the leader's flock");
				helper.assertTrue(maxSpread[0] <= 12, "flock spread too far: " + maxSpread[0]);
				helper.assertTrue(tooClose[0] <= pairs[0] * 0.05, "birds too close too often: " + tooClose[0] + "/" + pairs[0]);
				double align = alignN[0] > 0 ? alignSum[0] / alignN[0] : 0;
				helper.assertTrue(align >= 0.5, "followers should fly roughly with the leader, mean cos " + align);
				all.forEach(Parrot::discard);
				helper.succeed();
			});
		});
	}

	/** A tamed parrot flies over to its idle owner and lands on the shoulder. */
	@GameTest(maxTicks = 900, padding = 48, skyAccess = true)
	public void tamedLandsOnShoulder(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			ServerPlayer owner = helper.makeMockServerPlayerInLevel();
			Vec3 standAt = abs(helper, 4.5, 13, 4.5);
			owner.snapTo(standAt.x, standAt.y, standAt.z, 0, 0);
			owner.setOnGround(true);
			Parrot p = wildBird(helper, 1.5, 13, 1.5);
			p.tame(owner);
			day(p);
			helper.onEachTick(() -> {
				owner.snapTo(standAt.x, standAt.y, standAt.z, 0, 0);
				owner.setOnGround(true);
			});
			helper.succeedWhen(() -> {
				helper.assertTrue(!owner.getShoulderEntityLeft().isEmpty() || !owner.getShoulderEntityRight().isEmpty(),
					"parrot should be on the shoulder: " + (p.isRemoved() ? "removed" : flight(p).describe()));
			});
		});
	}

	/** Owner far away: vanilla's teleport-to-owner still works. */
	@GameTest(maxTicks = 200, padding = 48, skyAccess = true)
	public void followOwnerTeleports(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			ServerPlayer owner = helper.makeMockServerPlayerInLevel();
			Vec3 standAt = abs(helper, 4.5, 13, 4.5);
			owner.snapTo(standAt.x, standAt.y, standAt.z, 0, 0);
			Parrot p = wildBird(helper, 4, 30, 30);
			p.tame(owner);
			day(p);
			flight(p).forceState(FlightMode.FLAP, 0.22, 0, 0);
			helper.succeedWhen(() -> {
				helper.assertTrue(p.distanceTo(owner) < 5, "parrot should come to its owner, distance " + p.distanceTo(owner));
				p.discard();
			});
		});
	}

	/** Free-running smoke test: a few birds around a tree for a minute of game time, all goals on. */
	@GameTest(maxTicks = 1300, padding = 48, skyAccess = true)
	public void freeRunningFlock(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			BirdTestRig.tree(helper, 2, 13, 2, 5);
			BirdTestRig.tree(helper, 6, 13, 6, 4);
			List<Parrot> birds = new ArrayList<>();
			for (int i = 0; i < 6; i++) {
				Parrot p = wildBird(helper, 1 + i, 14, 4);
				day(p);
				birds.add(p);
			}
			int[] stuck = new int[6];
			int[] worst = {0};
			int[] landedSamples = {0};
			helper.onEachTick(() -> {
				for (int i = 0; i < 6; i++) {
					FlightMode m = flight(birds.get(i)).mode();
					stuck[i] = (m == FlightMode.STALL || m == FlightMode.STUMBLE || m == FlightMode.HOVER) ? stuck[i] + 1 : 0;
					worst[0] = Math.max(worst[0], stuck[i]);
					if (flight(birds.get(i)).landed()) {
						landedSamples[0]++;
					}
				}
			});
			helper.runAfterDelay(1200, () -> {
				for (Parrot p : birds) {
					helper.assertTrue(p.isAlive(), "bird died");
				}
				helper.assertTrue(worst[0] < 100, "a bird was stuck stalling/hovering for " + worst[0] + " ticks");
				helper.assertTrue(landedSamples[0] > 6 * 1200 * 0.15, "birds should spend a good share of time landed, landed samples " + landedSamples[0]);
				birds.forEach(Parrot::discard);
				helper.succeed();
			});
		});
	}
}
