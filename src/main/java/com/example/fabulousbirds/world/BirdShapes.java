package com.example.fabulousbirds.world;

import com.example.fabulousbirds.FabulousBird;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Block shapes as a bird meets them. Fences, walls and closed fence gates are 1.5 blocks tall to everyone (so nothing
 * jumps over them), but a bird sitting on one should sit on what you see: for birds their collision is their outline
 * (top at 1.0, a low wall piece a little lower). Players and other mobs keep the tall hitbox.
 */
public final class BirdShapes {
	private BirdShapes() {
	}

	/** Blocks whose hitbox reaches above their visible top. */
	public static boolean tallHitbox(final BlockState state) {
		return state.getBlock() instanceof FenceBlock || state.getBlock() instanceof WallBlock || state.getBlock() instanceof FenceGateBlock;
	}

	/** Whether the entity asking for a collision shape is one of our birds (vanilla parrots included). */
	public static boolean forBird(final CollisionContext context) {
		return context instanceof EntityCollisionContext entity && entity.getEntity() instanceof FabulousBird;
	}

	/**
	 * The collision shape a bird meets at {@code pos}: the vanilla one, except the outline for fences, walls and closed
	 * gates. Use this instead of {@code state.getCollisionShape(level, pos)} wherever bird code reads a block's height.
	 */
	public static VoxelShape collision(final BlockGetter level, final BlockPos pos, final BlockState state) {
		VoxelShape shape = state.getCollisionShape(level, pos);
		return !shape.isEmpty() && tallHitbox(state) ? state.getShape(level, pos) : shape;
	}
}
