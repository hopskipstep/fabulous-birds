package com.example.fabulousbirds.registry;

import com.example.fabulousbirds.FabulousBirds;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

public final class ModItems {
	private static final ResourceKey<Item> SONGBIRD_SPAWN_EGG_KEY = ResourceKey.create(Registries.ITEM, FabulousBirds.id("songbird_spawn_egg"));
	/** Spawns one songbird of a random variant (the {@code Variant} entity data in the egg's components overrides it). */
	public static final Item SONGBIRD_SPAWN_EGG = Registry.register(BuiltInRegistries.ITEM, SONGBIRD_SPAWN_EGG_KEY,
		new SpawnEggItem(new Item.Properties().spawnEgg(ModEntities.SONGBIRD).setId(SONGBIRD_SPAWN_EGG_KEY)));
	private static final ResourceKey<Item> SEAGULL_SPAWN_EGG_KEY = ResourceKey.create(Registries.ITEM, FabulousBirds.id("seagull_spawn_egg"));
	public static final Item SEAGULL_SPAWN_EGG = Registry.register(BuiltInRegistries.ITEM, SEAGULL_SPAWN_EGG_KEY,
		new SpawnEggItem(new Item.Properties().spawnEgg(ModEntities.SEAGULL).setId(SEAGULL_SPAWN_EGG_KEY)));

	private ModItems() {
	}

	public static void init() {
		// In the Spawn Eggs tab, each in alphabetical order among the vanilla eggs (the seagull's after the salmon's, the
		// songbird's after the snow golem's).
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> {
			for (Item egg : List.of(SEAGULL_SPAWN_EGG, SONGBIRD_SPAWN_EGG)) {
				String path = BuiltInRegistries.ITEM.getKey(egg).getPath();
				Optional<Item> previous = BuiltInRegistries.ITEM.stream()
					.filter(item -> item instanceof SpawnEggItem && item != egg)
					.filter(item -> {
						Identifier id = BuiltInRegistries.ITEM.getKey(item);
						return id.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && id.getPath().compareTo(path) < 0;
					})
					.max(Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).getPath()));
				if (previous.isPresent()) {
					output.insertAfter(previous.get(), egg);
				} else {
					output.prepend(egg);
				}
			}
		});
	}
}
