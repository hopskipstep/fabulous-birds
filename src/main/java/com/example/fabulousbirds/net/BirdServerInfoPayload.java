package com.example.fabulousbirds.net;

import com.example.fabulousbirds.FabulousBirds;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server to client on join: "this server runs Fabulous Birds", plus the flight gravity for the bank estimate. */
public record BirdServerInfoPayload(int protocol, float flightGravity) implements CustomPacketPayload {
	public static final int PROTOCOL = 1;
	public static final Type<BirdServerInfoPayload> TYPE = new Type<>(FabulousBirds.id("server_info"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BirdServerInfoPayload> CODEC = StreamCodec.composite(
		ByteBufCodecs.VAR_INT, BirdServerInfoPayload::protocol,
		ByteBufCodecs.FLOAT, BirdServerInfoPayload::flightGravity,
		BirdServerInfoPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
