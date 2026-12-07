package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.brain;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.ai.goal.BirdGoal;
import com.example.fabulousbirds.ai.goal.FishingGoal;
import com.example.fabulousbirds.ai.goal.GroundForageGoal;
import com.example.fabulousbirds.ai.goal.PerchIdleGoal;
import com.example.fabulousbirds.ai.goal.SeedEatingGoal;
import com.example.fabulousbirds.ai.goal.ShoreFlightGoal;
import com.example.fabulousbirds.ai.goal.SkyFlightGoal;
import com.example.fabulousbirds.ai.goal.SoarGoal;
import com.example.fabulousbirds.ai.goal.WanderFlightGoal;
import com.example.fabulousbirds.mixin.MobAccessor;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.phys.Vec3;

/** A player walking up startles every bird, whatever its entity id. */
public class StartleGameTest {
	/** Calls the shared player check on each of its ticks, the way the perch, forage and seed goals do. */
	private static final class WatchGoal extends BirdGoal {
		WatchGoal(final Mob bird) {
			super(bird, EnumSet.noneOf(Goal.Flag.class));
		}

		@Override
		public boolean canUse() {
			return true;
		}

		@Override
		public void tick() {
			this.checkPlayerStartle();
		}
	}

	/**
	 * Vanilla runs most goals only on every other tick (when tick count plus entity id is even). Before 1.0.2 the
	 * player check ran when the tick count was a multiple of 10, which never happens on those ticks for birds with an
	 * odd id: half the birds never noticed a player.
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 120)
	public void playerStartlesBirdsOfEitherId(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 20);
			List<Parrot> birds = new ArrayList<>();
			List<ServerPlayer> players = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				Parrot p = BirdTestRig.bird(helper, 2.5 + i * 5, 13, 2.5);
				brain(p).setBoldness(0.0F);
				brain(p).startleCooldownUntil = Long.MAX_VALUE / 2; // no alarm wave from the others: only the player counts
				((MobAccessor) p).fabulousbirds$goalSelector().addGoal(1, new WatchGoal(p));
				birds.add(p);
			}
			boolean odd = birds.stream().anyMatch(b -> (b.getId() & 1) == 1);
			boolean even = birds.stream().anyMatch(b -> (b.getId() & 1) == 0);
			helper.assertTrue(odd && even, "the birds should have odd and even ids");
			long start = helper.getLevel().getGameTime();
			for (int i = 0; i < 4; i++) {
				players.add(survivalPlayer(helper, new Vec3(2.5 + i * 5, 13, 4.0)));
			}
			helper.runAfterDelay(60, () -> {
				for (Parrot p : birds) {
					helper.assertTrue(brain(p).startledAt >= start, "bird with id " + p.getId() + " never noticed the player");
				}
				birds.forEach(Mob::discard);
				players.forEach(ServerPlayer::discard);
				helper.succeed();
			});
		});
	}

	/**
	 * A bird sitting still turns its head to watch a player within 8 blocks (the look-at-player goal). Before this fix that
	 * pushed aside the goals that check how close the player is, so a bird watching a player let them walk right up to
	 * it. Here the player strolls round the bird at 4.5 blocks (too far to scare a bold bird) until the bird has followed
	 * them with its head for 30 ticks while resting, then steps in close: the bird must flee within 12 ticks (it checks
	 * every 10). Its calm take-off goals are removed, so it can't just fly off first. Old code: the bird only ever
	 * watched from the look goal, never while resting, so the player never gets to step in and the test fails.
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 4000)
	public void watchingSongbirdStillNoticesThePlayer(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			Mob bird = BirdTestRig.wildSongbird(helper, 8.5, 13, 8.5);
			watchThenStepIn(helper, bird, 1.5, g -> g instanceof WanderFlightGoal || g instanceof SkyFlightGoal);
		});
	}

	/** The same for a seagull, whose distance to a walking player is shorter (1.44 blocks for a bold gull). */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 4000)
	public void watchingSeagullStillNoticesThePlayer(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			Mob bird = BirdTestRig.wildSeagull(helper, 8.5, 13, 8.5);
			watchThenStepIn(helper, bird, 1.0,
				g -> g instanceof ShoreFlightGoal || g instanceof SoarGoal || g instanceof FishingGoal);
		});
	}

	/**
	 * After a rest a bird has a short pause (3 s) in which the take-off and foraging goals get their chance. Nothing in
	 * that pause checked for players, so a player could walk right up to a bird that stayed put. Here the player stands
	 * 12 blocks off while the bird rests (on stone, so it doesn't forage, and with its take-off goals removed, so it stays)
	 * and steps in to 1.5 blocks the moment the rest ends: the bird must flee within 12 ticks (it checks every 10).
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 1500)
	public void songbirdNoticesThePlayerAfterItsRest(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			Mob bird = BirdTestRig.wildSongbird(helper, 8.5, 13, 8.5);
			stepInAfterRest(helper, bird, g -> g instanceof WanderFlightGoal || g instanceof SkyFlightGoal);
		});
	}

	/** The same for a parrot. */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 1500)
	public void parrotNoticesThePlayerAfterItsRest(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			Mob bird = BirdTestRig.wildBird(helper, 8.5, 13, 8.5);
			stepInAfterRest(helper, bird, g -> g instanceof WanderFlightGoal || g instanceof SoarGoal);
		});
	}

	/**
	 * A songbird down on the grass is there to feed, so it never rests there; but it doesn't feed in the rain. Before
	 * this fix nothing then checked for players, and a player could walk right up to it. Here it sits on grass in the
	 * rain (its take-off goals removed, so it stays) and, once well settled, the player steps in to 1.5 blocks: it must
	 * flee within 22 ticks (it checks every 10, and at the end of a little hop it can be between two goals for a moment). The rain environment puts the test in a batch of its own, so the rain
	 * doesn't reach the other tests, and clears the weather again afterwards.
	 */
	@GameTest(padding = 32, skyAccess = true, maxTicks = 600, environment = "fabulousbirds:rain")
	public void songbirdOnGrassNoticesThePlayerInTheRain(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			// BirdTestRig.start clears the weather for every test, the environment's rain included: turn it back on.
			helper.getLevel().getServer().setWeatherParameters(0, 24000, true, false);
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					helper.setBlock(x, 12, z, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
				}
			}
			Mob bird = BirdTestRig.wildSongbird(helper, 8.5, 13, 8.5);
			((MobAccessor) bird).fabulousbirds$goalSelector().removeAllGoals(g -> g instanceof WanderFlightGoal || g instanceof SkyFlightGoal);
			brain(bird).setBoldness(1.0F); // a bold bird still flees at 1.5 blocks
			brain(bird).phaseOverride = RoutineClock.Phase.DAY; // daytime: only the rain keeps it from feeding
			ServerPlayer player = survivalPlayer(helper, new Vec3(8.5, 13, 8.5 + 12));
			long[] landedAt = {-1};
			long[] steppedInAt = {-1};
			helper.onEachTick(() -> {
				long now = helper.getLevel().getGameTime();
				Vec3 pos = bird.position();
				if (steppedInAt[0] < 0) {
					player.snapTo(pos.x, pos.y, pos.z + 12, 0, 0); // far enough not to scare it
					if (landedAt[0] < 0 && flight(bird).landed()) {
						landedAt[0] = now;
					}
					if (landedAt[0] >= 0 && now - landedAt[0] > 200) { // well past the short pause after landing
						helper.assertTrue(helper.getLevel().isRaining(), "it should be raining by now");
						steppedInAt[0] = now;
						player.snapTo(pos.x, pos.y, pos.z + 1.5, 0, 0);
					}
					return;
				}
				player.snapTo(pos.x, pos.y, pos.z + 1.5, 0, 0);
				if (brain(bird).startledAt >= steppedInAt[0]) {
					player.discard();
					bird.discard();
					helper.succeed();
				} else if (now - steppedInAt[0] > 22) {
					helper.fail("a songbird on grass in the rain let a player stand 1.5 blocks away for over a second; running goals: "
						+ runningGoals(bird));
				}
			});
		});
	}

	private static void stepInAfterRest(final GameTestHelper helper, final Mob bird,
		final java.util.function.Predicate<Goal> takeOffGoals) {
		((MobAccessor) bird).fabulousbirds$goalSelector().removeAllGoals(takeOffGoals);
		brain(bird).setBoldness(1.0F); // the shyest distance is beside the point: a bold bird still flees at 1.5 blocks
		brain(bird).phaseOverride = RoutineClock.Phase.DAY;
		ServerPlayer player = survivalPlayer(helper, new Vec3(8.5, 13, 8.5 + 12));
		boolean[] rested = {false};
		long[] steppedInAt = {-1};
		helper.onEachTick(() -> {
			long now = helper.getLevel().getGameTime();
			Vec3 pos = bird.position();
			if (steppedInAt[0] < 0) {
				player.snapTo(pos.x, pos.y, pos.z + 12, 0, 0); // far enough not to scare it or catch its eye
				boolean resting = checksForPlayers(bird);
				if (rested[0] && !resting && flight(bird).landed()) {
					steppedInAt[0] = now; // the rest just ended: step in
					player.snapTo(pos.x, pos.y, pos.z + 1.5, 0, 0);
				}
				rested[0] = resting;
				return;
			}
			player.snapTo(pos.x, pos.y, pos.z + 1.5, 0, 0);
			if (brain(bird).startledAt >= steppedInAt[0]) {
				player.discard();
				bird.discard();
				helper.succeed();
			} else if (now - steppedInAt[0] > 12) {
				helper.fail("the bird's rest ended and it let a player stand 1.5 blocks away for over half a second; running goals: "
					+ runningGoals(bird));
			}
		});
	}

	private static void watchThenStepIn(final GameTestHelper helper, final Mob bird, final double close,
		final java.util.function.Predicate<Goal> takeOffGoals) {
		((MobAccessor) bird).fabulousbirds$goalSelector().removeAllGoals(takeOffGoals);
		brain(bird).setBoldness(1.0F); // a walking player scares it only within 2.52 blocks (gull: 1.44)
		brain(bird).phaseOverride = RoutineClock.Phase.DAY;
		Vec3 seat = new Vec3(8.5, 13, 8.5);
		ServerPlayer player = survivalPlayer(helper, seat.add(0, 0, 4.5));
		long[] steppedInAt = {-1};
		double[] angle = {0};
		int[] watchedFor = {0};
		helper.onEachTick(() -> {
			long now = helper.getLevel().getGameTime();
			Vec3 pos = bird.position();
			if (steppedInAt[0] < 0) {
				// The player strolls round the bird, so only a bird really following them with its head counts as watching.
				angle[0] += Math.toRadians(2);
				player.snapTo(pos.x + Math.sin(angle[0]) * 4.5, pos.y, pos.z + Math.cos(angle[0]) * 4.5, 0, 0);
				helper.assertTrue(brain(bird).startledAt < 0 || now - brain(bird).startledAt > 200,
					"the bird was startled from 4.5 blocks, too far for this test");
				// Only watching while it rests counts: that is when a bird must keep noticing players (it watches them from
				// its rest). Before the fix it only ever watched from the look goal, which had pushed the rest aside.
				watchedFor[0] = flight(bird).landed() && watching(bird, player) && checksForPlayers(bird) ? watchedFor[0] + 1 : 0;
				if (watchedFor[0] >= 30) {
					steppedInAt[0] = now;
				}
				helper.assertTrue(helper.getTick() < 3500, "in 3500 ticks the bird never watched the player for 30 ticks while"
					+ " resting (so while checking for players); running goals: " + runningGoals(bird));
				return;
			}
			player.snapTo(pos.x + Math.sin(angle[0]) * close, pos.y, pos.z + Math.cos(angle[0]) * close, 0, 0);
			if (brain(bird).startledAt >= steppedInAt[0]) {
				player.discard();
				bird.discard();
				helper.succeed();
			} else if (!checksForPlayers(bird)) {
				// Its rest ran out just now: a short pause follows a rest, in which nothing checks for players (another gap
				// than the one tested here). The player steps back out and tries again.
				steppedInAt[0] = -1;
				watchedFor[0] = 0;
			} else if (now - steppedInAt[0] > 12) {
				helper.fail("the bird watched the player " + close + " blocks away for over half a second and never noticed them; running goals: "
					+ runningGoals(bird));
			}
		});
	}

	/** One of the goals that check how close a player is ({@code BirdGoal.checkPlayerStartle}) is running. */
	private static boolean checksForPlayers(final Mob bird) {
		return ((MobAccessor) bird).fabulousbirds$goalSelector().getAvailableGoals().stream().filter(WrappedGoal::isRunning)
			.map(WrappedGoal::getGoal).anyMatch(g -> g instanceof PerchIdleGoal || g instanceof GroundForageGoal
				|| g instanceof SeedEatingGoal || g instanceof FishingGoal);
	}

	/** The bird's head is turned toward the player (whichever goal turned it). */
	private static boolean watching(final Mob bird, final ServerPlayer player) {
		double toPlayer = Math.toDegrees(Math.atan2(-(player.getX() - bird.getX()), player.getZ() - bird.getZ()));
		return Math.abs(net.minecraft.util.Mth.wrapDegrees(bird.getYHeadRot() - toPlayer)) < 20;
	}

	private static String runningGoals(final Mob bird) {
		return ((MobAccessor) bird).fabulousbirds$goalSelector().getAvailableGoals().stream().filter(WrappedGoal::isRunning)
			.map(w -> w.getGoal().getClass().getSimpleName()).toList().toString();
	}

	/** A survival player in the level (the helper's own mock player always counts as creative, which never startles). */
	static ServerPlayer survivalPlayer(final GameTestHelper helper, final Vec3 rel) {
		var server = helper.getLevel().getServer();
		var profile = new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "test-walker");
		var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false);
		ServerPlayer player = new ServerPlayer(server, helper.getLevel(), profile, cookie.clientInformation()) {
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
		player.snapTo(helper.absoluteVec(rel));
		return player;
	}
}
