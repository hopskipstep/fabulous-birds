package com.example.fabulousbirds.mixin;

import com.example.fabulousbirds.world.BirdShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Birds bump into a fence, wall or closed gate where you see it, not half a block above it, so they sit on top of
 * the post instead of floating over it (see {@link BirdShapes}). Fences get their collision from
 * {@link CrossCollisionBlock}, which glass panes and iron bars share; {@link BirdShapes#tallHitbox} leaves those alone.
 */
@Mixin({CrossCollisionBlock.class, WallBlock.class, FenceGateBlock.class})
abstract class BirdFenceShapeMixin {
	@Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true)
	private void fabulousbirds$birdsSitOnTheVisibleTop(final BlockState state, final BlockGetter level, final BlockPos pos,
		final CollisionContext context, final CallbackInfoReturnable<VoxelShape> cir) {
		if (BirdShapes.forBird(context) && BirdShapes.tallHitbox(state) && !cir.getReturnValue().isEmpty()) {
			cir.setReturnValue(state.getShape(level, pos));
		}
	}
}
