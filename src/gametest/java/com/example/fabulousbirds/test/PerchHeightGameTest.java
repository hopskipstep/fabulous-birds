package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.Spots;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Fences, walls and closed gates: 1.5 tall to everyone else, but birds sit on their visible top (1.0). */
public class PerchHeightGameTest {
	private static final List<Block> TALL = List.of(Blocks.OAK_FENCE, Blocks.COBBLESTONE_WALL, Blocks.OAK_FENCE_GATE);

	/** Birds meet the outline; a pig still meets the tall hitbox; an open gate is no obstacle to either. */
	@GameTest(maxTicks = 40)
	public void birdsMeetTheVisibleTopOfFencesAndWalls(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			Mob bird = BirdTestRig.songbird(helper, 1.5, 4, 1.5);
			Mob pig = helper.spawn(EntityTypes.PIG, new Vec3(3.5, 2, 1.5));
			pig.setNoAi(true);
			for (int i = 0; i < TALL.size(); i++) {
				BlockPos rel = new BlockPos(1 + 2 * i, 2, 4);
				helper.setBlock(rel, TALL.get(i));
				BlockPos pos = helper.absolutePos(rel);
				var state = helper.getLevel().getBlockState(pos);
				double forBird = state.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(bird)).max(Direction.Axis.Y);
				double forPig = state.getCollisionShape(helper.getLevel(), pos, CollisionContext.of(pig)).max(Direction.Axis.Y);
				helper.assertTrue(Math.abs(forBird - 1.0) < 1.0E-6, state + ": a bird should meet the top at 1.0, was " + forBird);
				helper.assertTrue(Math.abs(forPig - 1.5) < 1.0E-6, state + ": a pig should still meet 1.5, was " + forPig);
				helper.assertTrue(Math.abs(Spots.topOf(helper.getLevel(), pos).y - pos.getY() - 1.0) < 1.0E-6, state + ": landing point should be at 1.0");
			}
			BlockPos gate = helper.absolutePos(new BlockPos(5, 2, 4));
			helper.getLevel().setBlockAndUpdate(gate, helper.getLevel().getBlockState(gate).setValue(FenceGateBlock.OPEN, true));
			helper.assertTrue(helper.getLevel().getBlockState(gate).getCollisionShape(helper.getLevel(), gate, CollisionContext.of(bird)).isEmpty(),
				"an open gate should stay open to birds");
			bird.discard();
			pig.discard();
			helper.succeed();
		});
	}

	/**
	 * Small birds hopping up onto a fence post from 1.5 to 3.4 blocks away (0.1 apart): every one ends on top of the
	 * 4-pixel post.
	 */
	@GameTest(maxTicks = 300, padding = 48, skyAccess = true)
	public void songbirdsHopOntoAFencePost(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 44);
			List<Mob> birds = new java.util.ArrayList<>();
			List<BlockPos> posts = new java.util.ArrayList<>();
			for (int i = 0; i < 20; i++) {
				int x = 2 + 4 * (i % 10);
				int z = 4 + 8 * (i / 10);
				helper.setBlock(x, 13, z, Blocks.OAK_FENCE);
				posts.add(helper.absolutePos(new BlockPos(x, 13, z)));
				double d = 1.5 + 0.1 * i;
				birds.add(BirdTestRig.songbird(helper, x + 0.5, 13, z + 0.5 + d));
			}
			helper.startSequence().thenIdle(10).thenExecute(() -> {
				for (int i = 0; i < 20; i++) {
					flight(birds.get(i)).landAt(TEST, Spots.topOf(helper.getLevel(), posts.get(i)), Urgency.NORMAL);
				}
			}).thenExecute(() -> helper.succeedWhen(() -> {
				for (int i = 0; i < 20; i++) {
					Mob bird = birds.get(i);
					String what = String.format("from %.1f blocks", 1.5 + 0.1 * i);
					helper.assertTrue(flight(bird).status(TEST) == IntentStatus.DONE, what + ": not landed: " + flight(bird).describe());
					helper.assertTrue(Math.abs(bird.getY() - posts.get(i).getY() - 1.0) < 0.01, what + ": should be on the post, at dy "
						+ (bird.getY() - posts.get(i).getY() - 1.0));
				}
				birds.forEach(Mob::discard);
			}));
		});
	}

	/** A parrot, a songbird and a gull each land on a fence post, a wall and a closed gate, feet on the visible top. */
	@GameTest(maxTicks = 500, padding = 48, skyAccess = true)
	public void birdsSitOnTopOfFencesAndWalls(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 20);
			Mob[] birds = new Mob[9];
			BlockPos[] tops = new BlockPos[9];
			for (int i = 0; i < 9; i++) {
				int x = 2 + 3 * (i % 3);
				int z = 4 + 6 * (i / 3);
				helper.setBlock(x, 13, z, TALL.get(i % 3));
				helper.setBlock(x, 14, z, TALL.get(i % 3));
				tops[i] = helper.absolutePos(new BlockPos(x, 14, z));
				double sx = x + 0.5;
				double sz = z - 10.5;
				birds[i] = switch (i / 3) {
					case 0 -> BirdTestRig.bird(helper, sx, 20, sz);
					case 1 -> BirdTestRig.songbird(helper, sx, 20, sz);
					default -> BirdTestRig.seagull(helper, sx, 20, sz);
				};
				BirdFlightControl f = flight(birds[i]);
				f.forceState(FlightMode.FLAP, 0.24, 0, 0);
				f.landAt(TEST, Spots.topOf(helper.getLevel(), tops[i]), Urgency.NORMAL);
			}
			helper.succeedWhen(() -> {
				for (int i = 0; i < 9; i++) {
					Mob bird = birds[i];
					BirdFlightControl f = flight(bird);
					String what = bird.getType().toShortString() + " on " + helper.getLevel().getBlockState(tops[i]).getBlock();
					helper.assertTrue(f.status(TEST) == IntentStatus.DONE && bird.onGround(), what + ": landing not done: " + f.describe());
					helper.assertTrue(Math.abs(bird.getY() - (tops[i].getY() + 1.0)) < 0.01, what + ": feet should be at the top, at " + bird.position());
					helper.assertTrue(Math.abs(bird.getX() - tops[i].getX() - 0.5) < 0.4 && Math.abs(bird.getZ() - tops[i].getZ() - 0.5) < 0.4,
						what + ": should be on the post, at " + bird.position());
				}
				for (Mob bird : birds) {
					bird.discard();
				}
			});
		});
	}
}
