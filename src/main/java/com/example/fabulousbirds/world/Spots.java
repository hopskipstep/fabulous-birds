package com.example.fabulousbirds.world;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/** Small block queries shared by the flight controller and the perch finder. */
public final class Spots {
	private Spots() {
	}

	/**
	 * Scans down from {@code (x, y, z)} for the first solid top surface a parrot can stand on: collision
	 * shape top at least half a block, no fluid above it, and two blocks of empty collision space above.
	 * Returns the standing point (block column centre, surface height) or null (water, void, no room).
	 */
	public static @Nullable Vec3 standableBelow(final Level level, final double x, final double y, final double z, final int maxDown) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Math.floor(x), Math.floor(y), Math.floor(z));
		for (int i = 0; i <= maxDown; i++) {
			if (pos.getY() < level.getMinY()) {
				return null;
			}
			if (!level.hasChunkAt(pos)) {
				return null;
			}
			BlockState state = level.getBlockState(pos);
			if (!state.getFluidState().isEmpty()) {
				return null;
			}
			VoxelShape shape = BirdShapes.collision(level, pos, state);
			if (!shape.isEmpty()) {
				return standableTop(level, pos) ? new Vec3(pos.getX() + 0.5, pos.getY() + shape.max(Direction.Axis.Y), pos.getZ() + 0.5) : null;
			}
			pos.move(Direction.DOWN);
		}
		return null;
	}

	/** Whether the top of {@code pos} is a place a parrot can stand: a solid-ish top and two blocks of room. */
	public static boolean standableTop(final Level level, final BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		VoxelShape shape = BirdShapes.collision(level, pos, state);
		if (shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.5) {
			return false;
		}
		BlockPos above = pos.above();
		BlockState aboveState = level.getBlockState(above);
		if (!aboveState.getFluidState().isEmpty() || !aboveState.getCollisionShape(level, above).isEmpty()) {
			return false;
		}
		BlockPos above2 = above.above();
		return level.getBlockState(above2).getCollisionShape(level, above2).isEmpty();
	}

	/** Standing point on top of {@code pos} (block centre, collision top as a bird meets it). */
	public static Vec3 topOf(final Level level, final BlockPos pos) {
		VoxelShape shape = BirdShapes.collision(level, pos, level.getBlockState(pos));
		double top = shape.isEmpty() ? 1.0 : shape.max(Direction.Axis.Y);
		return new Vec3(pos.getX() + 0.5, pos.getY() + top, pos.getZ() + 0.5);
	}

	/**
	 * The water surface in this column, if its top (by the motion-blocking heightmap) is open water at least two blocks
	 * deep with air above: the point a swimming bird floats at. Null otherwise (land, a puddle, ice, under a roof).
	 */
	public static @Nullable Vec3 waterSurface(final Level level, final double x, final double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Math.floor(x), 0, Math.floor(z));
		if (!level.hasChunkAt(pos)) {
			return null;
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) - 1;
		pos.setY(top);
		FluidState fluid = level.getFluidState(pos);
		if (!fluid.is(FluidTags.WATER) || !level.getBlockState(pos.above()).isAir()
			|| !level.getFluidState(pos.below()).is(FluidTags.WATER)) {
			return null;
		}
		return new Vec3(pos.getX() + 0.5, top + fluid.getHeight(level, pos), pos.getZ() + 0.5);
	}

	/** A random open-water point within {@code radius} of {@code centre} (a few tries), or null if there is none. */
	public static @Nullable Vec3 openWater(final Level level, final Vec3 centre, final double radius, final RandomSource random, final int tries) {
		for (int i = 0; i < tries; i++) {
			double a = random.nextDouble() * Math.PI * 2;
			double r = Math.sqrt(random.nextDouble()) * radius;
			Vec3 water = waterSurface(level, centre.x + Math.cos(a) * r, centre.z + Math.sin(a) * r);
			if (water != null) {
				return water;
			}
		}
		return null;
	}

	/** Height of the water surface the bird is in or just above (searching up to 2 blocks up), or NaN if not in water. */
	public static double surfaceAbove(final Level level, final Vec3 at) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Math.floor(at.x), Math.floor(at.y), Math.floor(at.z));
		if (!level.getFluidState(pos).is(FluidTags.WATER)) {
			pos.move(Direction.DOWN);
			if (!level.getFluidState(pos).is(FluidTags.WATER)) {
				return Double.NaN;
			}
		}
		for (int i = 0; i < 24; i++) {
			BlockPos above = pos.above();
			if (!level.getFluidState(above).is(FluidTags.WATER)) {
				return pos.getY() + level.getFluidState(pos).getHeight(level, pos);
			}
			pos.set(above);
		}
		return pos.getY() + 1.0;
	}
}
