package com.example.fabulousbirds.test;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.mixin.MobAccessor;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.phys.Vec3;

/** Helpers for flight gametests: spawn a goal-less parrot, reach its controller, clean up. */
final class BirdTestRig {
	/** A token standing in for "the test" as intent owner. */
	static final Object TEST = new Object();

	private BirdTestRig() {
	}

	private static final java.util.List<com.example.fabulousbirds.debug.TrajectoryProbe> PROBES = new java.util.ArrayList<>();

	static {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (var probe : PROBES) {
				probe.write();
			}
			PROBES.clear();
		});
	}

	/** A parrot at a position relative to the test, with every goal removed so only the test drives it. */
	static Parrot bird(final GameTestHelper helper, final double x, final double y, final double z) {
		return harness(helper, helper.spawn(EntityTypes.PARROT, new Vec3(x, y, z)));
	}

	/** A songbird, goal-less like {@link #bird}. */
	static com.example.fabulousbirds.entity.Songbird songbird(final GameTestHelper helper, final double x, final double y, final double z) {
		return harness(helper, helper.spawn(com.example.fabulousbirds.registry.ModEntities.SONGBIRD, new Vec3(x, y, z)));
	}

	/** A songbird with its normal goals running. */
	static com.example.fabulousbirds.entity.Songbird wildSongbird(final GameTestHelper helper, final double x, final double y, final double z) {
		var bird = songbird(helper, x, y, z);
		((MobAccessor) bird).fabulousbirds$goalSelector().removeAllGoals(goal -> true);
		com.example.fabulousbirds.ai.BirdGoals.registerSongbird(bird, ((MobAccessor) bird).fabulousbirds$goalSelector());
		BirdBrain brain = brain(bird);
		brain.testHarness = false;
		brain.flockExcluded = false;
		return bird;
	}

	/** A seagull, goal-less like {@link #bird}. */
	static com.example.fabulousbirds.entity.Seagull seagull(final GameTestHelper helper, final double x, final double y, final double z) {
		return harness(helper, helper.spawn(com.example.fabulousbirds.registry.ModEntities.SEAGULL, new Vec3(x, y, z)));
	}

	/** A seagull with its normal goals running. */
	static com.example.fabulousbirds.entity.Seagull wildSeagull(final GameTestHelper helper, final double x, final double y, final double z) {
		var bird = seagull(helper, x, y, z);
		((MobAccessor) bird).fabulousbirds$goalSelector().removeAllGoals(goal -> true);
		com.example.fabulousbirds.ai.BirdGoals.registerSeagull(bird, ((MobAccessor) bird).fabulousbirds$goalSelector());
		BirdBrain brain = brain(bird);
		brain.testHarness = false;
		brain.flockExcluded = false;
		bird.setHome(bird.blockPosition());
		return bird;
	}

	private static <T extends net.minecraft.world.entity.Mob> T harness(final GameTestHelper helper, final T parrot) {
		String test = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).walk(st -> st
			.filter(fr -> fr.getDeclaringClass() != BirdTestRig.class).findFirst().map(StackWalker.StackFrame::getMethodName).orElse("test"))
			.replaceAll("^lambda\\$(\\w+)\\$.*$", "$1");
		var probe = new com.example.fabulousbirds.debug.TrajectoryProbe(2000,
			java.nio.file.Path.of("probe", test + "-" + parrot.getId() + ".csv"));
		PROBES.add(probe);
		((MobAccessor) parrot).fabulousbirds$goalSelector().removeAllGoals(goal -> true);
		BirdBrain brain = brain(parrot);
		brain.testHarness = true;
		brain.flockExcluded = true;
		parrot.setPersistenceRequired();
		flight(parrot).probe = probe;
		return parrot;
	}

	/** A parrot with its normal goals running (only the probe attached). */
	static Parrot wildBird(final GameTestHelper helper, final double x, final double y, final double z) {
		Parrot parrot = bird(helper, x, y, z);
		((MobAccessor) parrot).fabulousbirds$goalSelector().removeAllGoals(goal -> true);
		com.example.fabulousbirds.ai.BirdGoals.register(parrot, ((MobAccessor) parrot).fabulousbirds$goalSelector());
		BirdBrain brain = brain(parrot);
		brain.testHarness = false;
		brain.flockExcluded = false;
		return parrot;
	}

	/** A small tree: a log trunk and a two-layer leaf crown, on top of a stone pad at {@code baseY}. */
	static void tree(final GameTestHelper helper, final int x, final int baseY, final int z, final int height) {
		for (int y = baseY; y < baseY + height; y++) {
			helper.setBlock(x, y, z, net.minecraft.world.level.block.Blocks.JUNGLE_LOG);
		}
		int top = baseY + height;
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				helper.setBlock(x + dx, top - 1, z + dz, (dx == 0 && dz == 0) ? net.minecraft.world.level.block.Blocks.JUNGLE_LOG.defaultBlockState()
					: net.minecraft.world.level.block.Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
				if (Math.abs(dx) <= 1 && Math.abs(dz) <= 1) {
					helper.setBlock(x + dx, top + 1, z + dz,
						net.minecraft.world.level.block.Blocks.JUNGLE_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
				}
			}
		}
	}

	static BirdFlightControl flight(final net.minecraft.world.entity.Mob parrot) {
		BirdFlightControl flight = ((FabulousBird) parrot).fabulousbirds$flight();
		if (flight == null) {
			throw new IllegalStateException("parrot has no flight control");
		}
		return flight;
	}

	static BirdBrain brain(final net.minecraft.world.entity.Mob parrot) {
		return ((FabulousBird) parrot).fabulousbirds$brain();
	}

	/**
	 * Force-loads the chunks around the test (outside the 8x8 structure entities would not tick), then runs
	 * {@code body} 10 ticks later from a sequence, where registering more callbacks is safe.
	 */
	static void start(final GameTestHelper helper, final Runnable body) {
		forceChunks(helper);
		helper.startSequence().thenIdle(10).thenExecute(body);
	}

	/**
	 * Like {@link #start}, but for tests with birds far out from the centre (up to 3 chunks): {@code body} runs only once
	 * every forced chunk ticks its entities. A chunk that wasn't loaded yet can take a while (it is loaded or generated
	 * in the background), and a bird spawned there sits frozen meanwhile: the terrain test's outermost lane now and then
	 * lost 80 ticks that way. Takes up to about 100 ticks, so the test needs the time for it.
	 */
	static void startWide(final GameTestHelper helper, final Runnable body) {
		forceChunks(helper);
		net.minecraft.core.BlockPos origin = helper.absolutePos(net.minecraft.core.BlockPos.ZERO);
		int cx = origin.getX() >> 4;
		int cz = origin.getZ() >> 4;
		helper.startSequence().thenIdle(10).thenWaitUntil(() -> {
			for (int dx = -3; dx <= 3; dx++) {
				for (int dz = -3; dz <= 3; dz++) {
					net.minecraft.core.BlockPos centre = new net.minecraft.core.BlockPos((cx + dx) * 16 + 8, origin.getY(), (cz + dz) * 16 + 8);
					helper.assertTrue(helper.getLevel().isPositionEntityTicking(centre), "chunks around the test still loading");
				}
			}
		}).thenExecute(body);
	}

	private static void forceChunks(final GameTestHelper helper) {
		net.minecraft.core.BlockPos origin = helper.absolutePos(net.minecraft.core.BlockPos.ZERO);
		int cx = origin.getX() >> 4;
		int cz = origin.getZ() >> 4;
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				helper.getLevel().setChunkForced(cx + dx, cz + dz, true);
			}
		}
		helper.getLevel().getServer().setWeatherParameters(24000, 0, false, false); // rain switches several behaviours off
	}

	/**
	 * Keeps the chunks under these birds loaded. {@link #start} force-loads only the chunks around the test, and birds
	 * that roam wide (sky flights, sky flocks) stop ticking beyond them: frozen in the air, they never land or despawn.
	 * Call every tick; {@link #unload} at the end.
	 */
	static void keepLoaded(final GameTestHelper helper, final java.util.Collection<? extends net.minecraft.world.entity.Entity> birds,
		final java.util.Set<Long> forced) {
		for (var b : birds) {
			if (b.isAlive()) {
				int cx = b.getBlockX() >> 4;
				int cz = b.getBlockZ() >> 4;
				if (forced.add((long) cx << 32 | cz & 0xFFFFFFFFL)) {
					helper.getLevel().setChunkForced(cx, cz, true);
				}
			}
		}
	}

	static void unload(final GameTestHelper helper, final java.util.Set<Long> forced) {
		for (long packed : forced) {
			helper.getLevel().setChunkForced((int) (packed >> 32), (int) packed, false);
		}
	}

	static Vec3 abs(final GameTestHelper helper, final double x, final double y, final double z) {
		return helper.absoluteVec(new Vec3(x, y, z));
	}

	/** Heading (radians, Minecraft yaw convention) from a to b. */
	static double heading(final Vec3 from, final Vec3 to) {
		return Math.atan2(-(to.x - from.x), to.z - from.z);
	}

	static void floor(final GameTestHelper helper, final int y, final int size) {
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				helper.setBlock(x, y, z, net.minecraft.world.level.block.Blocks.STONE);
			}
		}
	}

	/** A 40x40 stone platform centred on the test, so free-running birds always have ground below. */
	static void bigFloor(final GameTestHelper helper, final int y) {
		for (int x = -16; x < 24; x++) {
			for (int z = -16; z < 24; z++) {
				helper.setBlock(x, y, z, net.minecraft.world.level.block.Blocks.GRASS_BLOCK);
			}
		}
	}
}
