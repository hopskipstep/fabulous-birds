package com.example.fabulousbirds.registry;

import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.entity.Songbird;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;

public final class ModEntities {
	public static final ResourceKey<EntityType<?>> SONGBIRD_KEY = ResourceKey.create(Registries.ENTITY_TYPE, FabulousBirds.id("songbird"));
	public static final EntityType<Songbird> SONGBIRD = Registry.register(BuiltInRegistries.ENTITY_TYPE, SONGBIRD_KEY,
		EntityType.Builder.of(Songbird::new, MobCategory.AMBIENT).sized(0.3F, 0.4F).eyeHeight(0.3F).clientTrackingRange(8)
			.build(SONGBIRD_KEY));
	public static final ResourceKey<EntityType<?>> SEAGULL_KEY = ResourceKey.create(Registries.ENTITY_TYPE, FabulousBirds.id("seagull"));
	public static final EntityType<Seagull> SEAGULL = Registry.register(BuiltInRegistries.ENTITY_TYPE, SEAGULL_KEY,
		EntityType.Builder.of(Seagull::new, MobCategory.AMBIENT).sized(0.4F, 0.55F).eyeHeight(0.48F).clientTrackingRange(10)
			.build(SEAGULL_KEY));

	private ModEntities() {
	}

	/** Spawn weight and group size come from the config (read once, at startup). */
	public static void init() {
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		FabricDefaultAttributeRegistry.register(SONGBIRD, Songbird.createAttributes());
		SpawnPlacements.register(SONGBIRD, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING, Songbird::checkSongbirdSpawnRules);
		// Wooded and grassy land; every variant can turn up anywhere (like tropical fish in warm oceans).
		if (cfg.songbirds.spawnWeight > 0) {
			BiomeModifications.addSpawn(
				BiomeSelectors.tag(BiomeTags.IS_FOREST)
					.or(BiomeSelectors.tag(BiomeTags.IS_TAIGA))
					.or(BiomeSelectors.tag(BiomeTags.IS_JUNGLE))
					.or(BiomeSelectors.tag(BiomeTags.IS_SAVANNA))
					.or(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW, Biomes.SWAMP,
						Biomes.MANGROVE_SWAMP, Biomes.CHERRY_GROVE)),
				MobCategory.AMBIENT, SONGBIRD, cfg.songbirds.spawnWeight, cfg.songbirds.groupSizeMin, cfg.songbirds.groupSizeMax);
		}

		FabricDefaultAttributeRegistry.register(SEAGULL, Seagull.createAttributes());
		SpawnPlacements.register(SEAGULL, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING, Seagull::checkSeagullSpawnRules);
		// Beaches and stony shores, a little rarer than songbirds in the woods, in ones, twos and threes.
		if (cfg.seagulls.spawnWeight > 0) {
			BiomeModifications.addSpawn(
				BiomeSelectors.tag(BiomeTags.IS_BEACH).or(BiomeSelectors.includeByKey(Biomes.STONY_SHORE)),
				MobCategory.AMBIENT, SEAGULL, cfg.seagulls.spawnWeight, cfg.seagulls.groupSizeMin, cfg.seagulls.groupSizeMax);
		}
	}
}
