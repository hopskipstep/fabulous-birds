package com.example.fabulousbirds.mixin;

import com.example.fabulousbirds.entity.SongbirdVariant;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Marks one natural spawn attempt so every songbird it spawns, across all its packs, shares one variant. */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMixin {
	@Inject(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
		at = @At("HEAD"))
	private static void fabulousbirds$beginAttempt(final MobCategory category, final ServerLevel level, final ChunkAccess chunk, final BlockPos center,
		final NaturalSpawner.SpawnPredicate predicate, final NaturalSpawner.AfterSpawnCallback callback, final CallbackInfo ci) {
		SongbirdVariant.beginSpawnAttempt();
	}

	@Inject(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
		at = @At("RETURN"))
	private static void fabulousbirds$endAttempt(final MobCategory category, final ServerLevel level, final ChunkAccess chunk, final BlockPos center,
		final NaturalSpawner.SpawnPredicate predicate, final NaturalSpawner.AfterSpawnCallback callback, final CallbackInfo ci) {
		SongbirdVariant.endSpawnAttempt();
	}
}
