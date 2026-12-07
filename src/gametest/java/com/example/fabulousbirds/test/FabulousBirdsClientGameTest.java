package com.example.fabulousbirds.test;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.ai.BirdGoals;
import com.example.fabulousbirds.client.debug.PathOverlay;
import com.example.fabulousbirds.debug.PathDebug;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.entity.SongbirdVariant;
import com.example.fabulousbirds.mixin.MobAccessor;
import com.example.fabulousbirds.registry.ModEntities;
import net.minecraft.world.entity.Mob;
import com.example.fabulousbirds.visual.BirdVisualState;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.phys.Vec3;

/**
 * Screenshot tour of the flight poses ({@code ./gradlew runClientGameTest}, shots in
 * build/run/clientGameTest/screenshots). Each scene is set up on the server, run until the bird is in the
 * wanted mode, then frozen with {@code /tick freeze} for the shot. This is also the only run that exercises
 * the client mixins (render state, renderer, model, rotations).
 *
 * Flat world: the ground top is y = -61, so scene blocks sit at y = -60.
 */
public class FabulousBirdsClientGameTest implements FabricClientGameTest {
	private static final double DEG = Math.PI / 180;

	@Override
	public void runTest(final ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getServer().runCommand("gamerule advance_time false");
			world.getServer().runCommand("gamerule spawn_mobs false");
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("weather clear");
			world.getConnection().waitForChunksRender();
			world.getServer().runCommand("gamemode spectator @a");
			context.waitTicks(220); // let the gamemode chat line fade

			check(context.computeOnClient(mc -> BirdVisualState.serverHasMod), "client should know the server runs the mod");

			if ("seagull".equals(System.getenv("FB_SCENES"))) { // quick run of the seagull scenes
				seagullScenes(context, world);
				return;
			}
			if ("songbird".equals(System.getenv("FB_SCENES"))) { // quick run of the songbird model scenes
				songbirdCloseUp(context, world);
				songbirdLineup(context, world);
				songbirdFlight(context, world);
				return;
			}
			if ("paths".equals(System.getenv("FB_SCENES"))) { // quick run of the path overlay scene
				pathOverlay(context, world);
				return;
			}
			glideSide(context, world);
			bankedOrbit(context, world);
			takeoff(context, world);
			flareAndPerch(context, world);
			flock(context, world);
			roostAtNight(context, world);
			songbirdCloseUp(context, world);
			songbirdLineup(context, world);
			songbirdFlight(context, world);
			songbirdFarAway(context, world);
			songbirdsInGlassCorridor(context, world);
			seedEating(context, world);
			skyFlock(context, world);
			pathOverlay(context, world);
			seagullScenes(context, world);
			naturalSpawning(context, world);
			performance(context, world);
		}
	}

	// ------------------------------------------------------------------------------------------------ scenes

	private static void glideSide(final ClientGameTestContext context, final TestSingleplayerContext world) {
		UUID id = spawnHarnessed(world, new Vec3(0.5, -50, -14), FlightMode.GLIDE, 0.22, 0, -8 * DEG);
		withFlight(world, id, (p, f) -> f.flyTo(BirdTestRig.TEST, new Vec3(0.5, -56, 30), Urgency.CALM));
		world.getServer().runCommand("tp @a 3.2 -52.3 0.5 90 0");
		waitBird(world, id, p -> p.getZ() >= 0.0, 200);
		freezeShot(context, world, "glide_side");
		kill(world, id);

		// Head-on and from above: are the wings spread?
		UUID front = spawnHarnessed(world, new Vec3(0.5, -50, -24), FlightMode.GLIDE, 0.22, 0, -8 * DEG);
		withFlight(world, front, (p, f) -> f.flyTo(BirdTestRig.TEST, new Vec3(0.5, -56, 30), Urgency.CALM));
		world.getServer().runCommand("tp @a 0.5 -53.6 1 180 0");
		waitBird(world, front, p -> p.getZ() >= -1.6, 300);
		logBird(world, front, "glide_front");
		freezeShot(context, world, "glide_front");
		world.getServer().runCommand("tp @a 0.5 -49.6 -0.3 180 89");
		context.waitTicks(2);
		freezeShot(context, world, "glide_top");
		kill(world, front);
	}

	private static void bankedOrbit(final ClientGameTestContext context, final TestSingleplayerContext world) {
		UUID id = spawnHarnessed(world, new Vec3(30.5, -50, -5), FlightMode.FLAP, 0.24, Math.PI / 2, 0);
		withFlight(world, id, (p, f) -> f.orbit(BirdTestRig.TEST, new Vec3(30.5, -50, 0.5), 4, true, false, 0));
		world.getServer().runCommand("tp @a 30.5 -49.3 0.5 180 8"); // in the middle of the circle, looking out
		context.waitTicks(80);
		waitBird(world, id, p -> Math.abs(flight(p).state.bank) > 25 * DEG && Math.abs(p.getX() - 30.5) < 0.6 && p.getZ() < 0.5, 300);
		freezeShot(context, world, "bank_orbit");
		// Chase camera: right behind and above the turning bird.
		world.getServer().runCommand("tick freeze");
		chaseCam(world, id, 2.6, 1.0);
		context.waitTicks(4);
		logBird(world, id, "bank_chase");
		context.takeScreenshot("bank_chase");
		world.getServer().runCommand("tick unfreeze");
		// Same bird, as a client connected to a server without the mod would draw it (subtle fallback).
		context.runOnClient(mc -> BirdVisualState.serverHasMod = false);
		context.waitTicks(2);
		freezeShot(context, world, "bank_orbit_vanilla_server_fallback");
		context.runOnClient(mc -> BirdVisualState.serverHasMod = true);
		kill(world, id);
	}

	private static void takeoff(final ClientGameTestContext context, final TestSingleplayerContext world) {
		UUID id = spawnHarnessed(world, new Vec3(60.5, -60, 0.5), FlightMode.GROUNDED, 0, 0, 0);
		world.getServer().runCommand("tp @a 63.5 -58.6 1.5 90 18");
		context.waitTicks(20);
		withFlight(world, id, (p, f) -> f.flyTo(BirdTestRig.TEST, new Vec3(60.5, -44, 24), Urgency.URGENT));
		waitBird(world, id, p -> flight(p).mode() == FlightMode.TAKEOFF && flight(p).modeTicks() >= 4, 100);
		logBird(world, id, "takeoff");
		freezeShot(context, world, "takeoff");
		kill(world, id);
	}

	private static void flareAndPerch(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("fill 90 -60 0 90 -59 0 minecraft:oak_fence");
		UUID id = spawnHarnessed(world, new Vec3(90.5, -52, -16), FlightMode.FLAP, 0.24, 0, 0);
		withFlight(world, id, (p, f) -> f.landAt(BirdTestRig.TEST, new Vec3(90.5, -58.0, 0.5), Urgency.NORMAL));
		
		world.getServer().runCommand("tp @a 93 -57.3 -1.5 65 8");
		waitBird(world, id, p -> flight(p).mode() == FlightMode.FLARE && flight(p).modeTicks() >= 3, 400);
		freezeShot(context, world, "flare");
		waitBird(world, id, p -> flight(p).mode() == FlightMode.SETTLE && flight(p).modeTicks() >= 3, 100);
		freezeShot(context, world, "settle");
		waitBird(world, id, p -> flight(p).status(BirdTestRig.TEST) == IntentStatus.DONE, 200);
		context.waitTicks(20);
		freezeShot(context, world, "perched_fence");
		kill(world, id);
	}

	private static void flock(final ClientGameTestContext context, final TestSingleplayerContext world) {
		UUID leader = spawnHarnessed(world, new Vec3(150.5, -48, -6), FlightMode.FLAP, 0.22, 0, 0);
		withFlight(world, leader, (p, f) -> {
			BirdBrain brain = ((FabulousBird) p).fabulousbirds$brain();
			brain.flockExcluded = false;
			brain.setBoldness(1.0F);
			f.orbit(BirdTestRig.TEST, new Vec3(150.5, -48, 4), 9, true, false, 0);
		});
		List<UUID> followers = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			UUID id = spawnWild(world, new Vec3(148.5 + i, -48 + (i % 2), -8 - (i % 3)));
			withFlight(world, id, (p, f) -> f.forceState(FlightMode.FLAP, 0.22, 0, 0));
			followers.add(id);
		}
		world.getServer().runCommand("tp @a 150.5 -40 -10 0 30");
		context.waitTicks(160);
		freezeShot(context, world, "flock");
		kill(world, leader);
		followers.forEach(id -> kill(world, id));
	}

	private static void roostAtNight(final ClientGameTestContext context, final TestSingleplayerContext world) {
		// A small jungle tree.
		world.getServer().runCommand("fill 180 -60 0 180 -55 0 minecraft:jungle_log");
		world.getServer().runCommand("fill 178 -56 -2 182 -56 2 minecraft:jungle_leaves[persistent=true] keep");
		world.getServer().runCommand("fill 179 -55 -1 181 -54 1 minecraft:jungle_leaves[persistent=true] keep");
		world.getServer().runCommand("time set 13500");
		UUID id = spawnWild(world, new Vec3(180.5, -50, -12));
		withFlight(world, id, (p, f) -> {
			((FabulousBird) p).fabulousbirds$brain().phaseOverride = RoutineClock.Phase.NIGHT;
			f.forceState(FlightMode.FLAP, 0.22, 0, 0);
		});
		world.getServer().runCommand("tp @a 182.5 -52.5 -2.5 40 35");
		waitBird(world, id, p -> ((Parrot) p).isInSittingPose(), 800);
		context.waitTicks(20);
		freezeShot(context, world, "roost_night");
		world.getServer().runCommand("time set 6000");
		kill(world, id);
	}

	/** 100 vanilla parrots vs 100 Fabulous Birds parrots in the same spot: logs the server's mean tick time. */
	private static void performance(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("tp @a 300 -40 0 0 60");
		long vanilla = measure(context, world, false);
		long fabulous = measure(context, world, true);
		System.out.printf(java.util.Locale.ROOT, "[fabulousbirds perf] 100 parrots: vanilla %.2f ms/tick, fabulous birds %.2f ms/tick%n",
			vanilla / 1.0e6, fabulous / 1.0e6);
	}

	private static long measure(final ClientGameTestContext context, final TestSingleplayerContext world, final boolean enabled) {
		List<UUID> ids = world.getServer().computeOnServer(server -> {
			com.example.fabulousbirds.FabulousBirdsConfig.get().enabled = enabled;
			List<UUID> list = new ArrayList<>();
			for (int i = 0; i < 100; i++) {
				Parrot p = EntityTypes.PARROT.create(overworld(server), EntitySpawnReason.COMMAND);
				p.snapTo(290 + (i % 10) * 2, -60 + (i % 3) * 4, -10 + (i / 10) * 2, i * 37, 0);
				p.setPersistenceRequired();
				overworld(server).addFreshEntity(p);
				list.add(p.getUUID());
			}
			com.example.fabulousbirds.FabulousBirdsConfig.get().enabled = true;
			return list;
		});
		context.waitTicks(200); // the server keeps a 100-tick window of tick times
		long nanos = world.getServer().computeOnServer(server -> server.getAverageTickTimeNanos());
		ids.forEach(id -> kill(world, id));
		context.waitTicks(20);
		return nanos;
	}

	/** One bird on a stone block, from the front, side, back and three-quarter view, close up. */
	private static void songbirdCloseUp(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("tp @a 190.5 -58 3 180 20");
		context.waitTicks(20);
		world.getServer().runCommand("setblock 190 -60 0 minecraft:stone");
		UUID id = spawnSongbird(world, new Vec3(190.5, -59, 0.5), 0, 0);
		context.waitTicks(20);
		String[][] views = {
			{"190.5 -59.6 1.75 180 15", "songbird_closeup_front"},
			{"191.75 -59.6 0.5 90 15", "songbird_closeup_side"},
			{"190.5 -59.6 -0.75 0 15", "songbird_closeup_back"},
			{"191.4 -59.25 1.4 135 35", "songbird_closeup_three_quarter"}};
		for (String[] view : views) {
			world.getServer().runCommand("tp @a " + view[0]);
			context.waitTicks(3);
			freezeShot(context, world, view[1]);
		}
		kill(world, id);
	}

	/** All variants side by side, in groups of four on a stone ledge. */
	private static void songbirdLineup(final ClientGameTestContext context, final TestSingleplayerContext world) {
		int[][] groups = {{0, 1, 2, 3}, {4, 5, 6, 7}, {8, 9}};
		String[] names = {"songbirds_variants_0_3", "songbirds_variants_4_7", "songbirds_variants_8_9"};
		for (int g = 0; g < groups.length; g++) {
			double x0 = 200 + g * 12;
			world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.1f -59.2 3.6 180 12", x0 + 2.4));
			context.waitTicks(20);
			world.getServer().runCommand(String.format(java.util.Locale.ROOT, "fill %d -60 0 %d -60 0 minecraft:stone", (int) x0 - 1, (int) x0 + 6));
			List<UUID> ids = new ArrayList<>();
			for (int i = 0; i < groups[g].length; i++) {
				ids.add(spawnSongbird(world, new Vec3(x0 + 0.5 + 1.3 * i, -59, 0.5), groups[g][i], 0));
			}
			context.waitTicks(30);
			freezeShot(context, world, names[g]);
			if (g == 0) {
				world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a %.1f -58.6 2.6 145 25", x0 + 4.6));
				context.waitTicks(4);
				freezeShot(context, world, "songbirds_variants_0_3_three_quarter");
			}
			ids.forEach(id -> kill(world, id));
		}
	}

	private static void songbirdFlight(final ClientGameTestContext context, final TestSingleplayerContext world) {
		// Gliding toward the camera.
		world.getServer().runCommand("tp @a 240.5 -53.6 1 180 0");
		context.waitTicks(20);
		UUID glider = spawnSongbird(world, new Vec3(240.5, -50, -24), 0, 0);
		withFlight(world, glider, (p, f) -> {
			f.forceState(FlightMode.GLIDE, 0.22, 0, -8 * DEG);
			f.flyTo(BirdTestRig.TEST, new Vec3(240.5, -56, 30), Urgency.CALM);
		});
		world.getServer().runCommand("tp @a 240.5 -53.6 1 180 0");
		waitBird(world, glider, p -> p.getZ() >= -1.8, 300);
		freezeShot(context, world, "songbird_glide_front");
		world.getServer().runCommand("tick freeze");
		chaseCam(world, glider, 1.8, 0.4);
		context.waitTicks(4);
		context.takeScreenshot("songbird_glide_chase");
		world.getServer().runCommand("tick unfreeze");
		kill(world, glider);

		// A wild flock taking off from the ground and flying around.
		world.getServer().runCommand("tp @a 262 -57 -5 0 15");
		context.waitTicks(20);
		List<UUID> flock = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			UUID id = world.getServer().computeOnServer(server -> {
				Songbird b = ModEntities.SONGBIRD.create(overworld(server), EntitySpawnReason.COMMAND);
				b.snapTo(260.5 + (flock.size() % 3), -60, 0.5 + flock.size(), 0, 0);
				b.setVariant(2);
				b.setPersistenceRequired();
				overworld(server).addFreshEntity(b);
				((FabulousBird) b).fabulousbirds$brain().phaseOverride = RoutineClock.Phase.DAY;
				return b.getUUID();
			});
			flock.add(id);
		}
		world.getServer().runCommand("tp @a 262 -57 -5 0 15");
		context.waitTicks(40);
		world.getServer().runOnServer(server -> {
			Songbird first = (Songbird) overworld(server).getEntity(flock.get(0));
			com.example.fabulousbirds.world.BirdLevelData data = com.example.fabulousbirds.world.BirdLevelData.get(overworld(server));
			data.startles.startle(first, first.position().add(0, 0, -3), overworld(server).getGameTime(), data.flocks.birds());
		});
		context.waitTicks(14);
		freezeShot(context, world, "songbird_flock_takeoff");
		flock.forEach(id -> kill(world, id));

		// Feeding on grass: a peck, and a sideways lean while scanning the ground.
		world.getServer().runCommand("tp @a 300.5 -59.4 2.4 180 25");
		context.waitTicks(20);
		UUID feeder = world.getServer().computeOnServer(server -> {
			Songbird b = ModEntities.SONGBIRD.create(overworld(server), EntitySpawnReason.COMMAND);
			b.snapTo(300.5, -60, 0.5, 0, 0);
			b.setPersistenceRequired();
			overworld(server).addFreshEntity(b);
			BirdBrain brain = ((FabulousBird) b).fabulousbirds$brain();
			brain.phaseOverride = RoutineClock.Phase.DAY;
			brain.flockExcluded = true;
			brain.nextSoarCheck = Long.MAX_VALUE / 2; // stay down here (no sky flight) for the feeding shots
			return b.getUUID();
		});
		waitBird(world, feeder, p -> ((Songbird) p).isPecking(), 900);
		context.waitTicks(6); // let the pecking ease in
		frozenLookShot(context, world, feeder, 90, 1.3, "songbird_peck"); // from the side
		// A few consecutive frames of the run of pecks (the camera stays where frozenLookShot put it).
		for (int i = 0; i < 4; i++) {
			context.waitTicks(1);
			context.takeScreenshot("songbird_peck_run_" + i);
		}
		waitBird(world, feeder, p -> Math.abs(((Songbird) p).lean) > 1.0F, 900);
		context.waitTicks(6); // let the lean ease in
		frozenLookShot(context, world, feeder, 0, 1.3, "songbird_side_lean"); // from the front
		kill(world, feeder);

		// Resting (night roost pose) next to an awake bird.
		world.getServer().runCommand("tp @a 281.5 -59 3.6 180 10");
		context.waitTicks(20);
		UUID resting = spawnSongbird(world, new Vec3(280.5, -59, 0.5), 6, 0);
		UUID awake = spawnSongbird(world, new Vec3(282.5, -59, 0.5), 6, 0);
		world.getServer().runCommand("fill 279 -60 0 283 -60 0 minecraft:oak_log");
		world.getServer().runOnServer(server -> ((Songbird) overworld(server).getEntity(resting)).fabulousbirds$setResting(true));
		world.getServer().runCommand("tp @a 281.5 -59 3.6 180 10");
		context.waitTicks(20);
		freezeShot(context, world, "songbird_resting_vs_awake");
		kill(world, resting);
		kill(world, awake);
	}

	/** Plains by day: with mob spawning on, songbird flocks appear on their own, each flock one variant. */
	private static void naturalSpawning(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("tp @a 400 -55 0 0 30");
		world.getServer().runCommand("gamemode creative @a"); // spectators do not cause mob spawning
		world.getServer().runCommand("time set 3000");
		world.getServer().runCommand("gamerule spawn_mobs true");
		context.waitTicks(900);
		String report = world.getServer().computeOnServer(server -> {
			List<Songbird> birds = overworld(server).getEntitiesOfClass(Songbird.class,
				new net.minecraft.world.phys.AABB(400 - 128, -64, -128, 400 + 128, 64, 128));
			java.util.Map<Integer, Integer> byVariant = new java.util.TreeMap<>();
			for (Songbird b : birds) {
				byVariant.merge(b.getVariant(), 1, Integer::sum);
			}
			return birds.size() + " songbirds, variants " + byVariant;
		});
		System.out.println("[fabulousbirds spawn] " + report);
		check(!report.startsWith("0 "), "songbirds should spawn naturally on plains by day");
		world.getServer().runCommand("gamerule spawn_mobs false");
		world.getServer().runCommand("kill @e[type=fabulousbirds:songbird]");
		world.getServer().runCommand("gamemode spectator @a");
		world.getServer().runCommand("time set 6000");
	}

	/**
	 * A songbird 64 blocks away, perched on an invisible barrier against the sky. Vanilla would stop drawing it at
	 * about 21 blocks (size based); with {@code client.render_distance} it stays visible. Shot with and without.
	 */
	private static void songbirdFarAway(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("tp @a 500.5 -40 0.5 180 0");
		context.waitTicks(40);
		world.getServer().runCommand("setblock 500 -41 -64 minecraft:barrier");
		UUID id = spawnSongbird(world, new Vec3(500.5, -40, -63.5), 6, 0);
		context.waitTicks(40);
		double distSqr = 64.0 * 64.0;
		check(context.computeOnClient(mc -> mc.level.getEntity(id) != null), "the far songbird should be tracked by the client");
		check(context.computeOnClient(mc -> mc.level.getEntity(id).shouldRenderAtSqrDistance(distSqr)), "a songbird 64 blocks away should render");
		freezeShot(context, world, "songbird_far_64_blocks");
		double saved = com.example.fabulousbirds.FabulousBirdsConfig.get().client.renderDistance;
		com.example.fabulousbirds.FabulousBirdsConfig.get().client.renderDistance = 16;
		check(context.computeOnClient(mc -> !mc.level.getEntity(id).shouldRenderAtSqrDistance(distSqr)), "with a short render distance it should not render");
		freezeShot(context, world, "songbird_far_64_blocks_vanilla_distance");
		com.example.fabulousbirds.FabulousBirdsConfig.get().client.renderDistance = saved;
		kill(world, id);
	}

	/**
	 * Wild songbirds in a 1-wide glass corridor fly along the walls. While the server says a bird is flying and the
	 * client draws it clear of the floor, the client must not show the ground pose (it used to take the wall for ground).
	 */
	private static void songbirdsInGlassCorridor(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("tp @a 600.5 -52 -3 0 20");
		context.waitTicks(30);
		world.getServer().runCommand("fill 599 -58 0 601 -53 13 minecraft:glass");
		world.getServer().runCommand("fill 600 -57 1 600 -54 12 minecraft:air");
		List<UUID> ids = world.getServer().computeOnServer(server -> {
			List<UUID> list = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				Songbird b = ModEntities.SONGBIRD.create(overworld(server), EntitySpawnReason.COMMAND);
				b.snapTo(600.5, -57, 2.5 + i * 4, 0, 0);
				b.setPersistenceRequired();
				overworld(server).addFreshEntity(b);
				list.add(b.getUUID());
			}
			return list;
		});
		int flyingTicks = 0;
		int groundPoseWhileFlying = 0;
		for (int tick = 0; tick < 600; tick++) {
			context.waitTicks(1);
			for (UUID id : ids) {
				boolean serverFlying = world.getServer().computeOnServer(server -> {
					Mob b = (Mob) overworld(server).getEntity(id);
					var f = ((FabulousBird) b).fabulousbirds$flight();
					return f.mode().airborne() && b.getY() > -57 + 0.1;
				});
				if (!serverFlying) {
					continue;
				}
				// The client draws positions 2-3 ticks late: right after take-off it still shows the bird on the floor.
				Boolean clientAir = context.computeOnClient(mc -> {
					var e = mc.level.getEntity(id);
					if (e == null || e.getY() < -57 + 0.1) {
						return null;
					}
					return e instanceof FabulousBird b && b.fabulousbirds$visual().airborne;
				});
				if (clientAir == null) {
					continue;
				}
				flyingTicks++;
				if (!clientAir) {
					groundPoseWhileFlying++;
				}
			}
		}
		System.out.println("[fabulousbirds corridor] flying ticks " + flyingTicks + ", ground pose while flying " + groundPoseWhileFlying);
		// Before the fix (whole box tested) this was about 60% of the flying ticks.
		check(flyingTicks > 100, "songbirds should fly in the corridor (" + flyingTicks + " ticks)");
		check(groundPoseWhileFlying <= 2, "ground pose while flying along the glass: " + groundPoseWhileFlying + " of " + flyingTicks);
		ids.forEach(id -> kill(world, id));
	}

	/**
	 * A small songbird flock flies to wheat seeds on the grass and pecks them up (screenshot); then a survival player
	 * walks up and the birds take off.
	 */
	private static void seedEating(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("gamemode survival @a");
		world.getServer().runCommand("tp @a 700.5 -60 14.5 180 25");
		context.waitTicks(40);
		List<UUID> ids = world.getServer().computeOnServer(server -> {
			List<UUID> list = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				Songbird b = ModEntities.SONGBIRD.create(overworld(server), EntitySpawnReason.COMMAND);
				b.snapTo(694.5 + i, -60, -8.5, 0, 0);
				b.setVariant(2 + i * 3);
				b.setPersistenceRequired();
				overworld(server).addFreshEntity(b);
				((FabulousBird) b).fabulousbirds$brain().phaseOverride = RoutineClock.Phase.DAY;
				list.add(b.getUUID());
			}
			net.minecraft.world.entity.item.ItemEntity seeds = new net.minecraft.world.entity.item.ItemEntity(overworld(server), 700.5, -59.8, 6.5,
				new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 12), 0, 0, 0);
			seeds.setPickUpDelay(32767);
			overworld(server).addFreshEntity(seeds);
			return list;
		});
		Predicate<Mob> eating = b -> ((MobAccessor) b).fabulousbirds$goalSelector().getAvailableGoals().stream()
			.anyMatch(g -> g.isRunning() && g.getGoal() instanceof com.example.fabulousbirds.ai.goal.SeedEatingGoal);
		int pecking = 0;
		for (int t = 0; t < 400 && pecking < 2; t += 5) {
			context.waitTicks(5);
			pecking = world.getServer().computeOnServer(server -> (int) ids.stream().map(id -> (Mob) overworld(server).getEntity(id))
				.filter(b -> eating.test(b) && ((FabulousBird) b).fabulousbirds$flight().landed() && b.distanceToSqr(700.5, -60, 6.5) < 1.5).count());
		}
		System.out.println("[fabulousbirds seeds] birds pecking at the seeds: " + pecking);
		check(pecking >= 2, "at least two songbirds should be pecking at the seeds (" + pecking + ")");
		world.getServer().runCommand("tp @a 700.5 -59.5 9.2 180 40");
		context.waitTicks(3);
		context.takeScreenshot("songbirds_eating_seeds");
		// Walk up to them (as a survival player, not sneaking): they should take off.
		world.getServer().runCommand("tp @a 700.5 -60 8.0 180 30");
		context.waitTicks(40);
		long flying = world.getServer().computeOnServer(server -> ids.stream().map(id -> (Mob) overworld(server).getEntity(id))
			.filter(b -> ((FabulousBird) b).fabulousbirds$flight().airborne()).count());
		System.out.println("[fabulousbirds seeds] airborne after the player walked up: " + flying);
		check(flying >= 2, "the songbirds should take off when a player walks up (" + flying + " flying)");
		ids.forEach(id -> kill(world, id));
		world.getServer().runCommand("kill @e[type=item]");
		world.getServer().runCommand("gamemode spectator @a");
		context.waitTicks(10);
	}

	/** {@code /fabulousbirds skyflock} on the plains: a big one-variant flock high up that stays there. */
	private static void skyFlock(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("time set noon");
		world.getServer().runCommand("tp @a 800.5 -59 0.5 0 -60");
		context.waitTicks(60);
		world.getServer().runCommand("execute as @p at @s run fabulousbirds skyflock");
		context.waitTicks(5);
		java.util.function.Supplier<List<Songbird>> flock = () -> world.getServer().computeOnServer(server ->
			overworld(server).getEntitiesOfClass(Songbird.class, new net.minecraft.world.phys.AABB(800, -60, 0, 801, -59, 1).inflate(200, 400, 200),
				b -> ((FabulousBird) b).fabulousbirds$brain().skyFlock));
		List<Songbird> birds = flock.get();
		java.util.Set<Integer> variants = new java.util.HashSet<>();
		birds.forEach(b -> variants.add(b.getVariant()));
		System.out.println("[fabulousbirds skyflock] spawned " + birds.size() + " birds, variants " + variants);
		check(birds.size() >= 16 && birds.size() <= 24, "a sky flock of 16-24 songbirds (" + birds.size() + ")");
		check(variants.size() == 1, "one variant per sky flock " + variants);
		// Let it fly for a while, then look up at it.
		context.waitTicks(400);
		double[] stats = world.getServer().computeOnServer(server -> {
			List<Songbird> now = overworld(server).getEntitiesOfClass(Songbird.class,
				new net.minecraft.world.phys.AABB(800, -60, 0, 801, -59, 1).inflate(200, 400, 200), b -> ((FabulousBird) b).fabulousbirds$brain().skyFlock);
			double minHeight = now.stream().mapToDouble(b -> b.getY() + 60).min().orElse(0);
			long flying = now.stream().filter(b -> ((FabulousBird) b).fabulousbirds$flight().airborne()).count();
			Vec3 mid = now.stream().map(Songbird::position).reduce(Vec3.ZERO, Vec3::add).scale(1.0 / Math.max(1, now.size()));
			return new double[] {now.size(), flying, minHeight, mid.x, mid.y, mid.z};
		});
		System.out.println(String.format(java.util.Locale.ROOT, "[fabulousbirds skyflock] after 20 s: %d birds, %d flying, lowest %.1f above ground",
			(int) stats[0], (int) stats[1], stats[2]));
		check(stats[0] >= 16 && stats[1] == stats[0], "all sky-flock birds should still be flying");
		check(stats[2] > 30, "the sky flock should stay high (" + stats[2] + ")");
		// Look up at the flock from below and a little to the side.
		double dx = stats[3] - 800.5, dz = stats[5] - 0.5;
		float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		double horiz = Math.sqrt(dx * dx + dz * dz);
		float pitch = (float) -Math.toDegrees(Math.atan2(stats[4] - (-58.4), Math.max(1, horiz)));
		world.getServer().runCommand(String.format(java.util.Locale.ROOT, "tp @a 800.5 -60 0.5 %.1f %.1f", yaw, pitch));
		context.waitTicks(3);
		context.takeScreenshot("sky_flock");
		// Up to two sky flocks per player: a second one is allowed, a third is refused.
		world.getServer().runCommand("execute as @p at @s run fabulousbirds skyflock");
		world.getServer().runCommand("execute as @p at @s run fabulousbirds skyflock");
		context.waitTicks(5);
		int flocks = world.getServer().computeOnServer(server -> (int) overworld(server).getEntitiesOfClass(Songbird.class,
				new net.minecraft.world.phys.AABB(800, -60, 0, 801, -59, 1).inflate(200, 400, 200), b -> ((FabulousBird) b).fabulousbirds$brain().skyFlock)
			.stream().map(b -> ((FabulousBird) b).fabulousbirds$brain().skyAnchor).distinct().count());
		System.out.println("[fabulousbirds skyflock] sky flocks after asking for two more: " + flocks);
		check(flocks == 2, "two sky flocks at most around a player (" + flocks + ")");
		world.getServer().runCommand("kill @e[type=fabulousbirds:songbird]");
		context.waitTicks(5);
	}

	/**
	 * {@code /fabulousbirds debug paths}: one parrot landing on a fence (gate, lane, spot), one circling, one wild parrot
	 * running its own goals; then the overlay is switched off again.
	 */
	private static void pathOverlay(final ClientGameTestContext context, final TestSingleplayerContext world) {
		world.getServer().runCommand("tp @a 1205 -45 -30 0 22");
		context.waitTicks(20);
		world.getServer().runCommand("fill 1200 -60 0 1200 -59 0 minecraft:oak_fence");
		UUID lander = spawnHarnessed(world, new Vec3(1200.5, -50, -20), FlightMode.FLAP, 0.24, 0, 0);
		withFlight(world, lander, (p, f) -> f.landAt(BirdTestRig.TEST, new Vec3(1200.5, -58.0, 0.5), Urgency.NORMAL));
		UUID circler = spawnHarnessed(world, new Vec3(1212.5, -52, -2), FlightMode.FLAP, 0.22, 0, 0);
		withFlight(world, circler, (p, f) -> f.orbit(BirdTestRig.TEST, new Vec3(1212.5, -52, 4), 6, true, false, 0));
		UUID wild = spawnWild(world, new Vec3(1195.5, -55, 4));
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().forEach(PathDebug::toggle));
		context.waitTicks(10);
		check(context.computeOnClient(mc -> PathOverlay.enabled()), "path overlay should be on after the toggle");
		waitBird(world, lander, p -> flight(p).describe().contains("land=APPROACH") && p.getZ() > -12, 200);
		logBird(world, lander, "paths_approach");
		world.getServer().runCommand("tp @a 1207.5 -52 -15 22 22");
		context.waitTicks(2);
		freezeShot(context, world, "paths_approach");
		waitBird(world, lander, p -> flight(p).mode() == FlightMode.FLARE || flight(p).status(BirdTestRig.TEST) == IntentStatus.DONE, 300);
		logBird(world, lander, "paths_final");
		freezeShot(context, world, "paths_final");
		world.getServer().runOnServer(server -> server.getPlayerList().getPlayers().forEach(PathDebug::toggle));
		context.waitTicks(5);
		check(!context.computeOnClient(mc -> PathOverlay.enabled()), "path overlay should be off after the second toggle");
		kill(world, lander);
		kill(world, circler);
		kill(world, wild);
	}

	private static final Object SCENE = new Object();

	/** A harnessed seagull (no goals of its own) for the scenes. */
	private static UUID spawnSeagull(final TestSingleplayerContext world, final Vec3 pos, final float yaw) {
		return world.getServer().computeOnServer(server -> {
			com.example.fabulousbirds.entity.Seagull b = ModEntities.SEAGULL.create(overworld(server), EntitySpawnReason.COMMAND);
			b.snapTo(pos.x, pos.y, pos.z, yaw, 0);
			b.setYHeadRot(yaw);
			b.yBodyRot = yaw;
			b.setPersistenceRequired();
			overworld(server).addFreshEntity(b);
			((MobAccessor) b).fabulousbirds$goalSelector().removeAllGoals(g -> true);
			BirdBrain brain = ((FabulousBird) b).fabulousbirds$brain();
			brain.testHarness = true;
			brain.flockExcluded = true;
			brain.phaseOverride = RoutineClock.Phase.DAY;
			return b.getUUID();
		});
	}

	private static com.example.fabulousbirds.entity.Seagull gull(final MinecraftServer server, final UUID id) {
		return (com.example.fabulousbirds.entity.Seagull) overworld(server).getEntity(id);
	}

	/**
	 * Seagulls on a strip of beach with a pool: standing (three views), holding a fish, pecking, floating, taking off
	 * from the water, flapping and gliding, and the plunge (diving, under water).
	 */
	private static void seagullScenes(final ClientGameTestContext context, final TestSingleplayerContext world) {
		// Beach x 390..420, z -12..12 at the surface (-61), a pool in it (x 404..418, z -8..8, 3 deep).
		world.getServer().runCommand("tp @a 398 -58 4 180 30");
		context.waitTicks(30); // the chunks must be loaded before fill works
		world.getServer().runCommand("fill 390 -61 -12 420 -61 12 minecraft:sand");
		world.getServer().runCommand("fill 404 -63 -8 418 -61 8 minecraft:water");
		context.waitTicks(5);

		// On a fence post and a wall: feet on the visible top, not floating half a block above it.
		world.getServer().runCommand("setblock 392 -60 -8 minecraft:oak_fence");
		world.getServer().runCommand("setblock 396 -60 -8 minecraft:cobblestone_wall");
		UUID onFence = spawnSeagull(world, new Vec3(392.5, -58.9, -7.5), 0);
		UUID onWall = spawnSeagull(world, new Vec3(396.5, -58.9, -7.5), 0);
		context.waitTicks(20);
		logBird(world, onFence, "seagull_on_fence");
		frozenLookShot(context, world, onFence, 90, 1.8, "seagull_on_fence");
		frozenLookShot(context, world, onWall, 90, 1.8, "seagull_on_wall");
		kill(world, onFence);
		kill(world, onWall);

		UUID standing = spawnSeagull(world, new Vec3(398.5, -60, 0.5), 0);
		context.waitTicks(10);
		frozenLookShot(context, world, standing, 90, 1.6, "seagull_side");
		frozenLookShot(context, world, standing, 35, 1.6, "seagull_three_quarter");
		frozenLookShot(context, world, standing, 0, 1.6, "seagull_front");
		frozenLookShot(context, world, standing, 180, 1.6, "seagull_back");
		world.getServer().runOnServer(server -> gull(server, standing).hold(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COD)));
		context.waitTicks(5);
		frozenLookShot(context, world, standing, 60, 1.4, "seagull_holding_cod");
		// From above and in front: the fish lies flat across the beak.
		world.getServer().runCommand("tick freeze");
		world.getServer().runOnServer(server -> {
			var g = gull(server, standing);
			double yaw = Math.toRadians(g.yBodyRot + 20);
			double x = g.getX() - Math.sin(yaw) * 1.0;
			double z = g.getZ() + Math.cos(yaw) * 1.0;
			float lookYaw = (float) Math.toDegrees(Math.atan2(-(g.getX() - x), g.getZ() - z));
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
				String.format(java.util.Locale.ROOT, "tp @a %.3f %.3f %.3f %.2f %.2f", x, g.getY() + 1.4 - 1.62, z, lookYaw, 50.0));
		});
		context.waitTicks(4);
		context.takeScreenshot("seagull_holding_cod_above");
		world.getServer().runCommand("tick unfreeze");
		world.getServer().runOnServer(server -> {
			gull(server, standing).setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
			gull(server, standing).gape(200);
		});
		context.waitTicks(6);
		frozenLookShot(context, world, standing, 90, 1.4, "seagull_calling");
		world.getServer().runOnServer(server -> gull(server, standing).setPecking(true));
		context.waitTicks(8);
		frozenLookShot(context, world, standing, 90, 1.4, "seagull_peck");
		world.getServer().runOnServer(server -> gull(server, standing).setPecking(false));
		world.getServer().runOnServer(server -> gull(server, standing).fabulousbirds$setResting(true));
		context.waitTicks(4);
		frozenLookShot(context, world, standing, 60, 1.4, "seagull_resting");
		kill(world, standing);

		// Floating on the pool, then a running take-off.
		UUID swimmer = spawnSeagull(world, new Vec3(408.5, -61.3, 0.5), 90);
		context.waitTicks(40);
		logBird(world, swimmer, "seagull_floating");
		frozenLookShot(context, world, swimmer, 70, 1.8, "seagull_floating");
		world.getServer().runOnServer(server -> flight(gull(server, swimmer)).flyTo(SCENE, new Vec3(400, -45, 0.5), Urgency.NORMAL));
		waitBird(world, swimmer, p -> flight(p).mode() == FlightMode.TAKEOFF && p.isInWater() && flight(p).modeTicks() >= 3, 200);
		frozenLookShot(context, world, swimmer, 90, 2.2, "seagull_water_takeoff");
		waitBird(world, swimmer, p -> flight(p).mode() == FlightMode.FLAP && flight(p).modeTicks() > 3, 200);
		frozenLookShot(context, world, swimmer, 90, 2.5, "seagull_flap_side");
		world.getServer().runCommand("tick freeze");
		chaseCam(world, swimmer, 2.5, 0.8);
		context.waitTicks(4);
		context.takeScreenshot("seagull_flap_chase");
		world.getServer().runCommand("tick unfreeze");
		world.getServer().runOnServer(server -> flight(gull(server, swimmer)).flyTo(SCENE, new Vec3(380, -56, 0.5), Urgency.CALM));
		waitBird(world, swimmer, p -> flight(p).mode() == FlightMode.GLIDE && flight(p).modeTicks() > 4, 300);
		frozenLookShot(context, world, swimmer, 90, 2.5, "seagull_glide_side");
		frozenLookShot(context, world, swimmer, 0, 3.0, "seagull_glide_front");
		kill(world, swimmer);

		// The plunge: a cod (no AI) 2 blocks down in the pool, a gull above it.
		UUID cod = world.getServer().computeOnServer(server -> {
			var fish = net.minecraft.world.entity.EntityTypes.COD.create(overworld(server), EntitySpawnReason.COMMAND);
			fish.snapTo(411.5, -63, 0.5, 0, 0);
			fish.setNoAi(true);
			fish.setPersistenceRequired();
			overworld(server).addFreshEntity(fish);
			return fish.getUUID();
		});
		UUID diver = spawnSeagull(world, new Vec3(396.5, -48, 0.5), -90);
		world.getServer().runOnServer(server -> {
			var g = gull(server, diver);
			flight(g).forceState(FlightMode.FLAP, 0.24, -90 * DEG, 0);
			flight(g).plunge(SCENE, new Vec3(411.5, -62.8, 0.5));
		});
		waitBird(world, diver, p -> flight(p).mode() == FlightMode.DIVE && flight(p).modeTicks() > 10, 400);
		logBird(world, diver, "seagull_dive");
		frozenLookShot(context, world, diver, 90, 3.0, "seagull_dive_side");
		waitBird(world, diver, p -> flight(p).mode() == FlightMode.PLUNGE && flight(p).modeTicks() > 3, 200);
		logBird(world, diver, "seagull_under_water");
		frozenLookShot(context, world, diver, 90, 2.5, "seagull_under_water");
		kill(world, diver);
		kill(world, cod);

		// Cost: the server tick with no gulls vs 20 free-running gulls (all their goals) and a few cod in the pool.
		world.getServer().runCommand("tp @a 398 -50 10 180 30");
		long none = gullTicks(context, world, 0);
		long twenty = gullTicks(context, world, 20);
		System.out.printf(java.util.Locale.ROOT, "[fabulousbirds perf] beach: no gulls %.2f ms/tick, 20 gulls %.2f ms/tick%n",
			none / 1.0e6, twenty / 1.0e6);
	}

	private static long gullTicks(final ClientGameTestContext context, final TestSingleplayerContext world, final int count) {
		List<UUID> ids = world.getServer().computeOnServer(server -> {
			List<UUID> list = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				var fish = net.minecraft.world.entity.EntityTypes.COD.create(overworld(server), EntitySpawnReason.COMMAND);
				fish.snapTo(406.5 + i * 3, -62.5, -4.5 + i * 3, 0, 0);
				fish.setPersistenceRequired();
				overworld(server).addFreshEntity(fish);
				list.add(fish.getUUID());
			}
			for (int i = 0; i < count; i++) {
				var g = ModEntities.SEAGULL.create(overworld(server), EntitySpawnReason.COMMAND);
				g.snapTo(392.5 + (i % 5) * 2, -60, -8.5 + (i / 5) * 4, i * 53, 0);
				g.setPersistenceRequired();
				overworld(server).addFreshEntity(g);
				g.setHome(g.blockPosition());
				((FabulousBird) g).fabulousbirds$brain().phaseOverride = RoutineClock.Phase.DAY;
				list.add(g.getUUID());
			}
			return list;
		});
		context.waitTicks(400); // gulls get going; the server keeps a 100-tick window of tick times
		long nanos = world.getServer().computeOnServer(server -> server.getAverageTickTimeNanos());
		ids.forEach(id -> kill(world, id));
		context.waitTicks(20);
		return nanos;
	}

	private static UUID spawnSongbird(final TestSingleplayerContext world, final Vec3 pos, final int variant, final float yaw) {
		return world.getServer().computeOnServer(server -> {
			Songbird b = ModEntities.SONGBIRD.create(overworld(server), EntitySpawnReason.COMMAND);
			b.snapTo(pos.x, pos.y, pos.z, yaw, 0);
			b.setYHeadRot(yaw);
			b.yBodyRot = yaw;
			b.setVariant(variant);
			b.setPersistenceRequired();
			overworld(server).addFreshEntity(b);
			((MobAccessor) b).fabulousbirds$goalSelector().removeAllGoals(g -> true);
			BirdBrain brain = ((FabulousBird) b).fabulousbirds$brain();
			brain.testHarness = true;
			brain.flockExcluded = true;
			return b.getUUID();
		});
	}

	// ------------------------------------------------------------------------------------------------ helpers

	private interface FlightAction {
		void run(Mob parrot, BirdFlightControl flight);
	}

	private static BirdFlightControl flight(final Mob p) {
		return ((FabulousBird) p).fabulousbirds$flight();
	}

	private static ServerLevel overworld(final MinecraftServer server) {
		return server.overworld();
	}

	private static UUID spawnHarnessed(final TestSingleplayerContext world, final Vec3 pos, final FlightMode mode, final double speed,
		final double heading, final double gamma) {
		return world.getServer().computeOnServer(server -> {
			Parrot p = EntityTypes.PARROT.create(overworld(server), EntitySpawnReason.COMMAND);
			p.snapTo(pos.x, pos.y, pos.z, (float) Math.toDegrees(heading), 0);
			p.setPersistenceRequired();
			overworld(server).addFreshEntity(p);
			((MobAccessor) p).fabulousbirds$goalSelector().removeAllGoals(g -> true);
			BirdBrain brain = ((FabulousBird) p).fabulousbirds$brain();
			brain.testHarness = true;
			brain.flockExcluded = true;
			if (mode != FlightMode.GROUNDED) {
				flight(p).forceState(mode, speed, heading, gamma);
			}
			return p.getUUID();
		});
	}

	private static UUID spawnWild(final TestSingleplayerContext world, final Vec3 pos) {
		return world.getServer().computeOnServer(server -> {
			Parrot p = EntityTypes.PARROT.create(overworld(server), EntitySpawnReason.COMMAND);
			p.snapTo(pos.x, pos.y, pos.z, 0, 0);
			p.setPersistenceRequired();
			overworld(server).addFreshEntity(p);
			((MobAccessor) p).fabulousbirds$goalSelector().removeAllGoals(g -> true);
			BirdGoals.register(p, ((MobAccessor) p).fabulousbirds$goalSelector());
			((FabulousBird) p).fabulousbirds$brain().phaseOverride = RoutineClock.Phase.DAY;
			return p.getUUID();
		});
	}

	private static void withFlight(final TestSingleplayerContext world, final UUID id, final FlightAction action) {
		world.getServer().runOnServer(server -> {
			if (overworld(server).getEntity(id) instanceof Mob p && p instanceof FabulousBird) {
				action.run(p, flight(p));
			}
		});
	}

	private static void waitBird(final TestSingleplayerContext world, final UUID id, final Predicate<Mob> condition, final int timeout) {
		world.getServer().waitFor(server -> overworld(server).getEntity(id) instanceof Mob p && p instanceof FabulousBird && condition.test(p), timeout);
	}

	/** Puts the spectator camera {@code back} blocks behind and {@code up} above the bird, looking along its heading. */
	private static void chaseCam(final TestSingleplayerContext world, final UUID id, final double back, final double up) {
		world.getServer().runOnServer(server -> {
			if (overworld(server).getEntity(id) instanceof Mob p && p instanceof FabulousBird) {
				double h = flight(p).state.heading;
				double x = p.getX() + Math.sin(h) * back;
				double z = p.getZ() - Math.cos(h) * back;
				double y = p.getY() + up - 1.4;
				float pitch = (float) Math.toDegrees(Math.atan2(up + 0.1, back));
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
					String.format(java.util.Locale.ROOT, "tp @a %.3f %.3f %.3f %.2f %.2f", x, y, z, Math.toDegrees(h), pitch));
			}
		});
	}

	/** Freeze, put the camera {@code dist} blocks from the bird at {@code yawOffset} from its facing, and shoot. */
	private static void frozenLookShot(final ClientGameTestContext context, final TestSingleplayerContext world, final UUID id,
		final double yawOffset, final double dist, final String name) {
		world.getServer().runCommand("tick freeze");
		world.getServer().runOnServer(server -> {
			if (overworld(server).getEntity(id) instanceof Mob p) {
				double yaw = Math.toRadians(p.yBodyRot + yawOffset);
				double x = p.getX() - Math.sin(yaw) * dist;
				double z = p.getZ() + Math.cos(yaw) * dist;
				double y = p.getY() + 0.35 - 1.62; // camera (eyes) a little above the bird
				float lookYaw = (float) Math.toDegrees(Math.atan2(-(p.getX() - x), p.getZ() - z));
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
					String.format(java.util.Locale.ROOT, "tp @a %.3f %.3f %.3f %.2f %.2f", x, y, z, lookYaw, 12.0));
			}
		});
		context.waitTicks(4);
		context.takeScreenshot(name);
		world.getServer().runCommand("tick unfreeze");
	}

	private static void logBird(final TestSingleplayerContext world, final UUID id, final String shot) {
		world.getServer().runOnServer(server -> {
			if (overworld(server).getEntity(id) instanceof Mob p && p instanceof FabulousBird) {
				System.out.println("[fabulousbirds shot " + shot + "] pos=" + p.position() + " " + flight(p).describe());
			} else {
				System.out.println("[fabulousbirds shot " + shot + "] bird missing");
			}
		});
	}

	private static void kill(final TestSingleplayerContext world, final UUID id) {
		world.getServer().runOnServer(server -> {
			if (overworld(server).getEntity(id) instanceof Mob p) {
				p.discard();
			}
		});
	}

	private static void freezeShot(final ClientGameTestContext context, final TestSingleplayerContext world, final String name) {
		world.getServer().runCommand("tick freeze");
		context.waitTicks(4);
		context.takeScreenshot(name);
		world.getServer().runCommand("tick unfreeze");
	}

	private static void check(final boolean condition, final String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
