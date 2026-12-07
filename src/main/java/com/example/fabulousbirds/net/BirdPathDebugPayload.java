package com.example.fabulousbirds.net;

import com.example.fabulousbirds.FabulousBirds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Server to client, only for players who switched on {@code /fabulousbirds debug paths}: what the flight autopilot of
 * each nearby bird is doing, a few times a second. {@code enabled == false} (no entries) switches the overlay off.
 */
public record BirdPathDebugPayload(boolean enabled, List<Entry> entries) implements CustomPacketPayload {
	public static final int MAX_ENTRIES = 64;
	private static final int MAX_LIST = 32;
	public static final Type<BirdPathDebugPayload> TYPE = new Type<>(FabulousBirds.id("path_debug"));

	/**
	 * One bird.
	 *
	 * @param mode        {@code FlightMode} ordinal
	 * @param kind        {@code IntentKind} ordinal
	 * @param status      {@code IntentStatus} ordinal
	 * @param urgency     {@code Urgency} ordinal
	 * @param landPhase   {@code LandPhase} ordinal, or -1 when not landing
	 * @param target      intent target (a landing spot, orbit centre, fly-to point)
	 * @param gate        landing approach gate, if planned
	 * @param aim         the point the autopilot steered for this tick, if any
	 * @param steer       desired velocity of a {@code STEER} intent (blocks/tick)
	 * @param circle      orbit / hold circle radius, 0 when not circling
	 * @param circleTopY  orbit ceiling of climb orbits and thermals, NaN otherwise
	 * @param speed       air speed, blocks/tick
	 * @param stamina     0..1
	 * @param goArounds   landing go-arounds so far
	 * @param owner       who gave the intent (goal class name, NAV, AUTO, FOREIGN)
	 * @param goals       the running goals, space separated
	 * @param leader      flock leader entity id, -1 if none or the bird leads
	 * @param perch       claimed perch block, if any
	 * @param unreachable landing spots this bird gave up on (avoided for a minute)
	 */
	public record Entry(int entityId, byte mode, byte kind, byte status, byte urgency, byte landPhase, Vec3 target, @Nullable Vec3 gate,
		@Nullable Vec3 aim, Vec3 steer, float circle, float circleTopY, float speed, float stamina, byte goArounds, String owner, String goals,
		int leader, @Nullable BlockPos perch, List<BlockPos> unreachable) {
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, BirdPathDebugPayload> CODEC = StreamCodec.of(
		(buf, payload) -> {
			buf.writeBoolean(payload.enabled);
			buf.writeVarInt(payload.entries.size());
			for (Entry e : payload.entries) {
				buf.writeVarInt(e.entityId);
				buf.writeByte(e.mode);
				buf.writeByte(e.kind);
				buf.writeByte(e.status);
				buf.writeByte(e.urgency);
				buf.writeByte(e.landPhase);
				writeVec(buf, e.target);
				writeOptionalVec(buf, e.gate);
				writeOptionalVec(buf, e.aim);
				writeVec(buf, e.steer);
				buf.writeFloat(e.circle);
				buf.writeFloat(e.circleTopY);
				buf.writeFloat(e.speed);
				buf.writeFloat(e.stamina);
				buf.writeByte(e.goArounds);
				buf.writeUtf(e.owner, 64);
				buf.writeUtf(e.goals, 256);
				buf.writeVarInt(e.leader + 1);
				buf.writeBoolean(e.perch != null);
				if (e.perch != null) {
					buf.writeBlockPos(e.perch);
				}
				buf.writeVarInt(Math.min(e.unreachable.size(), MAX_LIST));
				for (int i = 0; i < Math.min(e.unreachable.size(), MAX_LIST); i++) {
					buf.writeBlockPos(e.unreachable.get(i));
				}
			}
		},
		buf -> {
			boolean enabled = buf.readBoolean();
			int n = Math.min(buf.readVarInt(), MAX_ENTRIES);
			List<Entry> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new Entry(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(),
					readVec(buf), readOptionalVec(buf), readOptionalVec(buf), readVec(buf), buf.readFloat(), buf.readFloat(), buf.readFloat(),
					buf.readFloat(), buf.readByte(), buf.readUtf(64), buf.readUtf(256), buf.readVarInt() - 1,
					buf.readBoolean() ? buf.readBlockPos() : null, readBlocks(buf)));
			}
			return new BirdPathDebugPayload(enabled, list);
		});

	private static List<BlockPos> readBlocks(final FriendlyByteBuf buf) {
		int n = Math.min(buf.readVarInt(), MAX_LIST);
		List<BlockPos> list = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			list.add(buf.readBlockPos());
		}
		return list;
	}

	private static void writeVec(final FriendlyByteBuf buf, final Vec3 v) {
		buf.writeDouble(v.x);
		buf.writeDouble(v.y);
		buf.writeDouble(v.z);
	}

	private static Vec3 readVec(final FriendlyByteBuf buf) {
		return new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
	}

	private static void writeOptionalVec(final FriendlyByteBuf buf, final @Nullable Vec3 v) {
		buf.writeBoolean(v != null);
		if (v != null) {
			writeVec(buf, v);
		}
	}

	private static @Nullable Vec3 readOptionalVec(final FriendlyByteBuf buf) {
		return buf.readBoolean() ? readVec(buf) : null;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
