package com.example.fabulousbirds.net;

import com.example.fabulousbirds.FabulousBirds;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server to client: the flight mode of some parrots, sent when it changes (about one or two changes a second
 * per bird during flap-glide flight). Clients smooth bank and pitch themselves from the interpolated motion.
 */
public record BirdFlightStatePayload(List<Entry> entries) implements CustomPacketPayload {
	public static final int MAX_ENTRIES = 256;
	public static final Type<BirdFlightStatePayload> TYPE = new Type<>(FabulousBirds.id("flight_state"));

	/**
	 * @param mode  {@code FlightMode} ordinal
	 * @param power flap power, 0..127 (thrust * 40)
	 */
	public record Entry(int entityId, byte mode, byte power) {
	}

	public static final StreamCodec<RegistryFriendlyByteBuf, BirdFlightStatePayload> CODEC = StreamCodec.of(
		(buf, payload) -> {
			buf.writeVarInt(payload.entries.size());
			for (Entry e : payload.entries) {
				buf.writeVarInt(e.entityId);
				buf.writeByte(e.mode);
				buf.writeByte(e.power);
			}
		},
		buf -> {
			int n = Math.min(buf.readVarInt(), MAX_ENTRIES);
			List<Entry> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new Entry(buf.readVarInt(), buf.readByte(), buf.readByte()));
			}
			return new BirdFlightStatePayload(list);
		});

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
