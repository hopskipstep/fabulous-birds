package com.example.fabulousbirds.net;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.debug.PathDebug;
import com.example.fabulousbirds.flight.BirdFlightControl;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/**
 * Server side of the optional flight-state sync. Only clients that registered the channel (that have the mod)
 * ever receive anything. Vanilla clients connect and play normally and see the new flight paths through the
 * vanilla position packets.
 */
public final class BirdSync {
	private static final Map<ServerLevel, Set<Mob>> DIRTY = new IdentityHashMap<>();

	private BirdSync() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(BirdServerInfoPayload.TYPE, BirdServerInfoPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BirdFlightStatePayload.TYPE, BirdFlightStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(BirdPathDebugPayload.TYPE, BirdPathDebugPayload.CODEC);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> PathDebug.forget(handler.getPlayer()));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			ServerPlayer player = handler.getPlayer();
			if (ServerPlayNetworking.canSend(player, BirdServerInfoPayload.TYPE)) {
				ServerPlayNetworking.send(player, new BirdServerInfoPayload(BirdServerInfoPayload.PROTOCOL,
					(float) FabulousBirdsConfig.get().flight.gravity));
			}
		});
		EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
			if (entity instanceof Mob parrot && parrot instanceof FabulousBird && enabled() && ServerPlayNetworking.canSend(player, BirdFlightStatePayload.TYPE)) {
				BirdFlightStatePayload.Entry e = entry(parrot);
				if (e != null) {
					ServerPlayNetworking.send(player, new BirdFlightStatePayload(List.of(e)));
				}
			}
		});
	}

	private static boolean enabled() {
		return FabulousBirdsConfig.get().network.sendFlightState;
	}

	private static BirdFlightStatePayload.Entry entry(final Mob parrot) {
		BirdFlightControl flight = parrot instanceof FabulousBird bird ? bird.fabulousbirds$flight() : null;
		if (flight == null) {
			return null;
		}
		int power = (int) Math.max(0, Math.min(127, Math.round(flight.state.thrust * 40)));
		return new BirdFlightStatePayload.Entry(parrot.getId(), (byte) flight.mode().ordinal(), (byte) power);
	}

	/** After a parrot's server tick: queue it if its visible flight state changed. */
	public static void afterTick(final Mob parrot) {
		BirdFlightControl flight = parrot instanceof FabulousBird bird ? bird.fabulousbirds$flight() : null;
		if (flight != null && flight.consumeDirty() && enabled() && parrot.level() instanceof ServerLevel level) {
			DIRTY.computeIfAbsent(level, l -> new LinkedHashSet<>()).add(parrot);
		}
	}

	/** End of the level tick: one batched packet per player for everything that changed. */
	public static void flush(final ServerLevel level) {
		Set<Mob> dirty = DIRTY.get(level);
		if (dirty == null || dirty.isEmpty()) {
			return;
		}
		Map<ServerPlayer, List<BirdFlightStatePayload.Entry>> batches = new HashMap<>();
		for (Mob parrot : dirty) {
			if (parrot.isRemoved()) {
				continue;
			}
			BirdFlightStatePayload.Entry e = entry(parrot);
			if (e == null) {
				continue;
			}
			for (ServerPlayer player : PlayerLookup.tracking(parrot)) {
				if (ServerPlayNetworking.canSend(player, BirdFlightStatePayload.TYPE)) {
					batches.computeIfAbsent(player, p -> new ArrayList<>()).add(e);
				}
			}
		}
		dirty.clear();
		batches.forEach((player, entries) -> {
			for (int i = 0; i < entries.size(); i += BirdFlightStatePayload.MAX_ENTRIES) {
				ServerPlayNetworking.send(player, new BirdFlightStatePayload(
					List.copyOf(entries.subList(i, Math.min(entries.size(), i + BirdFlightStatePayload.MAX_ENTRIES)))));
			}
		});
	}

	public static void clear() {
		DIRTY.clear();
	}
}
