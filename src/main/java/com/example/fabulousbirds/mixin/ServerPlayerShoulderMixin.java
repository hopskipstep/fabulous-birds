package com.example.fabulousbirds.mixin;

import com.example.fabulousbirds.Birds;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Quiet nights: parrots riding on a player's shoulder don't call or imitate mobs at night either. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerShoulderMixin {
	@Inject(method = "playShoulderEntityAmbientSound", at = @At("HEAD"), cancellable = true)
	private void fabulousbirds$quietShoulder(final CompoundTag parrot, final CallbackInfo ci) {
		if (Birds.quietNight(((ServerPlayer) (Object) this).level())) {
			ci.cancel();
		}
	}
}
