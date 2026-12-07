package com.example.fabulousbirds;

import com.example.fabulousbirds.debug.BirdCommands;
import com.example.fabulousbirds.debug.PathDebug;
import com.example.fabulousbirds.net.BirdSync;
import com.example.fabulousbirds.registry.ModEntities;
import com.example.fabulousbirds.registry.ModItems;
import com.example.fabulousbirds.registry.ModSounds;
import com.example.fabulousbirds.world.BirdLevelData;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FabulousBirds implements ModInitializer {
	public static final String MOD_ID = "fabulousbirds";
	public static final Logger LOGGER = LoggerFactory.getLogger("Fabulous Birds");

	public static Identifier id(final String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		FabulousBirdsConfig.load();
		ModSounds.init();
		ModEntities.init();
		ModItems.init();
		BirdSync.init();
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			BirdLevelData.tick(level);
			com.example.fabulousbirds.world.SkyFlockSpawner.tick(level);
			BirdSync.flush(level);
			PathDebug.tick(level);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BirdLevelData.clear();
			BirdSync.clear();
			PathDebug.clear();
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> BirdCommands.register(dispatcher));
	}
}
