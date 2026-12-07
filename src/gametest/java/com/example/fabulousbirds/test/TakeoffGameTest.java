package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.abs;
import static com.example.fabulousbirds.test.BirdTestRig.bird;
import static com.example.fabulousbirds.test.BirdTestRig.brain;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Take-off toward open space ({@code flight.open_takeoff}) and skipping landing spots the bird can't get to
 * ({@code flight.skip_unreachable}).
 */
public class TakeoffGameTest {
	private static final BlockState LEAVES = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);

	/**
	 * On the ground under a wide leaf roof 4 blocks up, heading for a point above and beyond it. The bird must get out
	 * from under the roof without flying into the leaves.
	 */
	@GameTest(maxTicks = 200, padding = 32, skyAccess = true)
	public void takesOffFromUnderACanopy(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			for (int x = 1; x <= 13; x++) {
				for (int z = 1; z <= 13; z++) {
					helper.setBlock(x, 17, z, LEAVES);
				}
			}
			Parrot parrot = bird(helper, 7.5, 13, 7.5);
			BirdFlightControl f = flight(parrot);
			Vec3 to = abs(helper, 7.5, 24, 22);
			int[] t = {0};
			int[] bumps = {0};
			helper.runAfterDelay(5, () -> f.flyTo(TEST, to, Urgency.NORMAL));
			helper.onEachTick(() -> {
				t[0]++;
				if (t[0] < 6) {
					return;
				}
				if (!parrot.onGround() && (parrot.horizontalCollision || parrot.verticalCollision)) {
					bumps[0]++;
				}
				if (parrot.getY() > helper.absolutePos(new BlockPos(0, 18, 0)).getY() + 0.5) {
					System.out.println("[fabulousbirds takeoff] under a canopy: above the leaves after " + (t[0] - 5) + " ticks, "
						+ bumps[0] + " ticks touching a block");
					helper.assertTrue(bumps[0] <= 2, "ticks touching a block: " + bumps[0]);
					parrot.discard();
					helper.succeed();
				}
			});
		});
	}

	/**
	 * On the ground in the corner of two 6-high walls, heading for a point behind the corner. The bird must launch out
	 * into the open and turn, not fly into the walls and crawl up them.
	 */
	@GameTest(maxTicks = 400, padding = 32, skyAccess = true)
	public void takesOffOutOfACorner(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 16);
			for (int i = 2; i <= 11; i++) {
				for (int y = 13; y <= 18; y++) {
					helper.setBlock(2, y, i, Blocks.STONE);
					helper.setBlock(i, y, 2, Blocks.STONE);
				}
			}
			Parrot parrot = bird(helper, 3.6, 13, 3.6);
			BirdFlightControl f = flight(parrot);
			Vec3 to = abs(helper, -8, 17, -8);
			int[] t = {0};
			int[] bumps = {0};
			helper.runAfterDelay(5, () -> f.flyTo(TEST, to, Urgency.NORMAL));
			helper.onEachTick(() -> {
				t[0]++;
				if (t[0] < 6) {
					return;
				}
				if (!parrot.onGround() && parrot.horizontalCollision) {
					bumps[0]++;
				}
				if (f.status(TEST) == IntentStatus.DONE || parrot.position().distanceTo(to) < 2.0) {
					System.out.println("[fabulousbirds takeoff] in a corner: got behind it after " + (t[0] - 5) + " ticks, "
						+ bumps[0] + " ticks against a wall");
					helper.assertTrue(bumps[0] <= 2, "ticks against a wall: " + bumps[0]);
					parrot.discard();
					helper.succeed();
				}
			});
		});
	}

	/**
	 * Three ranked spots: a log top shut inside a leaf ball (best), a fence post out of sight behind a wall, one in the
	 * open. The choice must skip the leaf ball (and remember it), but not the post behind the wall, which is reachable.
	 */
	@GameTest(maxTicks = 100, padding = 32, skyAccess = true)
	public void perchChoiceSkipsAClosedPocket(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BlockPos inside = leafBallWithLog(helper);
			for (int x = 0; x <= 6; x++) {
				for (int y = 13; y <= 18; y++) {
					helper.setBlock(x, y, 3, Blocks.STONE);
				}
			}
			helper.setBlock(3, 13, 6, Blocks.OAK_FENCE);
			BlockPos behind = helper.absolutePos(new BlockPos(3, 13, 6));
			helper.setBlock(20, 13, 0, Blocks.OAK_FENCE);
			BlockPos open = helper.absolutePos(new BlockPos(20, 13, 0));
			Parrot parrot = bird(helper, 3.5, 16, -4);
			List<PerchFinder.Perch> ranked = List.of(perch(inside, 1.0, 3.0), perch(behind, 1.5, 2.0), perch(open, 1.5, 1.0));
			PerchFinder.Perch perch = PerchFinder.firstReachable(parrot, ranked);
			helper.assertTrue(perch != null, "should choose a perch");
			helper.assertValueEqual(perch.block(), behind, "perch");
			helper.assertTrue(brain(parrot).isUnreachable(inside, helper.getLevel().getGameTime()), "the closed spot should be remembered");
			helper.assertFalse(brain(parrot).isUnreachable(behind, helper.getLevel().getGameTime()), "the post behind the wall is reachable");
			parrot.discard();
			helper.succeed();
		});
	}

	/** Told to land in the leaf ball anyway: the landing fails, and the spot is remembered so it isn't picked again. */
	@GameTest(maxTicks = 400, padding = 32, skyAccess = true)
	public void failedLandingIsRemembered(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BlockPos inside = leafBallWithLog(helper);
			Parrot parrot = bird(helper, 4, 17, -4);
			BirdFlightControl f = flight(parrot);
			f.landAt(TEST, new Vec3(inside.getX() + 0.5, inside.getY() + 1.0, inside.getZ() + 0.5), Urgency.NORMAL);
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.FAILED, "landing should have failed: " + f.describe());
				helper.assertTrue(brain(parrot).isUnreachable(inside, helper.getLevel().getGameTime()), "should remember the spot");
				parrot.discard();
			});
		});
	}

	private static PerchFinder.Perch perch(final BlockPos block, final double top, final double score) {
		return new PerchFinder.Perch(block, new Vec3(block.getX() + 0.5, block.getY() + top, block.getZ() + 0.5), score);
	}

	/** A 5×5×5 ball of leaves (x 10..14, y 13..17, z 10..14) round a log with one air block above it; returns the log top. */
	private static BlockPos leafBallWithLog(final GameTestHelper helper) {
		for (int x = 10; x <= 14; x++) {
			for (int y = 13; y <= 17; y++) {
				for (int z = 10; z <= 14; z++) {
					helper.setBlock(x, y, z, LEAVES);
				}
			}
		}
		for (int y = 12; y <= 15; y++) {
			helper.setBlock(12, y, 12, Blocks.OAK_LOG);
		}
		helper.setBlock(12, 16, 12, Blocks.AIR);
		return helper.absolutePos(new BlockPos(12, 15, 12));
	}
}
