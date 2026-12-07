package com.example.fabulousbirds.debug;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.mixin.MobAccessor;
import com.example.fabulousbirds.net.BirdPathDebugPayload;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

/**
 * Server side of the path overlay: the players who switched it on get a snapshot of every bird's autopilot near them
 * every {@link #INTERVAL} ticks. Nobody watching costs nothing.
 */
public final class PathDebug {
	/** Birds this far from a watching player (horizontally and vertically) are shown. */
	public static final double RANGE = 64;
	public static final int INTERVAL = 2;
	private static final Set<UUID> WATCHERS = new HashSet<>();

	private PathDebug() {
	}

	public static boolean watching(final ServerPlayer player) {
		return WATCHERS.contains(player.getUUID());
	}

	/** Switches the overlay for {@code player} on or off; returns the new state. */
	public static boolean toggle(final ServerPlayer player) {
		boolean on = !WATCHERS.remove(player.getUUID());
		if (on) {
			WATCHERS.add(player.getUUID());
		} else if (ServerPlayNetworking.canSend(player, BirdPathDebugPayload.TYPE)) {
			ServerPlayNetworking.send(player, new BirdPathDebugPayload(false, List.of()));
		}
		return on;
	}

	public static boolean canShow(final ServerPlayer player) {
		return ServerPlayNetworking.canSend(player, BirdPathDebugPayload.TYPE);
	}

	public static void forget(final ServerPlayer player) {
		WATCHERS.remove(player.getUUID());
	}

	public static void clear() {
		WATCHERS.clear();
	}

	/** End of a level tick. */
	public static void tick(final ServerLevel level) {
		if (WATCHERS.isEmpty() || level.getGameTime() % INTERVAL != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (!WATCHERS.contains(player.getUUID()) || !canShow(player)) {
				continue;
			}
			AABB box = player.getBoundingBox().inflate(RANGE);
			List<Mob> birds = level.getEntitiesOfClass(Mob.class, box,
				m -> m instanceof FabulousBird b && b.fabulousbirds$flight() != null && m.isAlive());
			birds.sort(Comparator.comparingDouble(m -> m.distanceToSqr(player)));
			List<BirdPathDebugPayload.Entry> entries = new ArrayList<>();
			for (Mob bird : birds) {
				if (entries.size() >= BirdPathDebugPayload.MAX_ENTRIES) {
					break;
				}
				entries.add(entry(bird));
			}
			ServerPlayNetworking.send(player, new BirdPathDebugPayload(true, entries));
		}
	}

	private static BirdPathDebugPayload.Entry entry(final Mob bird) {
		FabulousBird fb = (FabulousBird) bird;
		BirdFlightControl flight = fb.fabulousbirds$flight();
		BirdBrain brain = fb.fabulousbirds$brain();
		StringBuilder goals = new StringBuilder();
		((MobAccessor) bird).fabulousbirds$goalSelector().getAvailableGoals().forEach(g -> {
			if (g.isRunning()) {
				if (!goals.isEmpty()) {
					goals.append(' ');
				}
				goals.append(g.getGoal().getClass().getSimpleName().replace("Goal", ""));
			}
		});
		int leader = -1;
		if (brain.flock != null && brain.flock.leader() != null && brain.flock.leader() != bird) {
			leader = brain.flock.leader().getId();
		}
		String g = goals.length() > 200 ? goals.substring(0, 200) : goals.toString();
		return flight.debugEntry(g, leader, brain.perch, brain.unreachable(bird.level().getGameTime()));
	}
}
