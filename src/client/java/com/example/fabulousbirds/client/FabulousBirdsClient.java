package com.example.fabulousbirds.client;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.client.debug.PathOverlay;
import com.example.fabulousbirds.net.BirdFlightStatePayload;
import com.example.fabulousbirds.net.BirdPathDebugPayload;
import com.example.fabulousbirds.net.BirdServerInfoPayload;
import com.example.fabulousbirds.visual.BirdVisualState;
import com.example.fabulousbirds.client.seagull.SeagullModel;
import com.example.fabulousbirds.client.seagull.SeagullRenderer;
import com.example.fabulousbirds.client.seagull.SeagullModel;
import com.example.fabulousbirds.client.seagull.SeagullRenderer;
import com.example.fabulousbirds.client.songbird.SongbirdModel;
import com.example.fabulousbirds.client.songbird.SongbirdRenderer;
import com.example.fabulousbirds.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.world.entity.Entity;

/** Client side: receives the optional flight-state packets; the poses themselves are applied by the client mixins. */
public class FabulousBirdsClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ModelLayerRegistry.registerModelLayer(SongbirdModel.LAYER, SongbirdModel::createBodyLayer);
		EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.SONGBIRD, SongbirdRenderer::new);
		ModelLayerRegistry.registerModelLayer(SeagullModel.LAYER, SeagullModel::createBodyLayer);
		EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.SEAGULL, SeagullRenderer::new);
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			BirdVisualState.serverHasMod = false;
			PathOverlay.reset();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BirdVisualState.serverHasMod = false;
			PathOverlay.reset();
		});
		ClientPlayNetworking.registerGlobalReceiver(BirdPathDebugPayload.TYPE, (payload, context) -> PathOverlay.receive(payload, context.client()));
		ClientTickEvents.END_CLIENT_TICK.register(PathOverlay::tick);
		ClientPlayNetworking.registerGlobalReceiver(BirdServerInfoPayload.TYPE, (payload, context) -> {
			BirdVisualState.serverHasMod = payload.protocol() >= 1;
			BirdVisualState.serverGravity = payload.flightGravity();
		});
		ClientPlayNetworking.registerGlobalReceiver(BirdFlightStatePayload.TYPE, (payload, context) -> {
			if (context.client().level == null) {
				return;
			}
			for (BirdFlightStatePayload.Entry e : payload.entries()) {
				Entity entity = context.client().level.getEntity(e.entityId());
				if (entity instanceof FabulousBird parrot) {
					parrot.fabulousbirds$visual().setServerState(e.mode(), e.power());
				}
			}
		});
	}
}
