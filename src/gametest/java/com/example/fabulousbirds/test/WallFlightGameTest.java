package com.example.fabulousbirds.test;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.visual.BirdVisualState;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

/**
 * Songbirds flying along walls must keep their flight pose. Clients get positions rounded to 1/4096 block, so a
 * bird flush against a wall is drawn a hair inside it; the pose's ground check must not take that wall for ground.
 */
public class WallFlightGameTest {
	@GameTest(maxTicks = 1300)
	public void wallHuggingKeepsFlightPose(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			// A glass corridor: inside x = 5, y = 13..16, z = 2..13 (1 wide, 4 tall, 12 long).
			for (int x = 4; x <= 6; x++) {
				for (int y = 12; y <= 17; y++) {
					for (int z = 1; z <= 14; z++) {
						boolean inside = x == 5 && y >= 13 && y <= 16 && z >= 2 && z <= 13;
						helper.setBlock(x, y, z, inside ? Blocks.AIR : Blocks.GLASS);
					}
				}
			}
			double floorY = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0, 13, 0)).y;
			List<Songbird> birds = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				birds.add(BirdTestRig.wildSongbird(helper, 5.5, 13.0, 3.5 + i * 4));
			}
			int[] t = {0};
			int[] wallTicks = {0};
			int[] oldCheckWrong = {0};
			int[] wrong = {0};
			helper.onEachTick(() -> {
				t[0]++;
				for (Songbird b : birds) {
					var flight = ((FabulousBird) b).fabulousbirds$flight();
					if (!flight.mode().airborne() || b.getY() < floorY + 0.1) {
						continue; // on or just above the floor: the ground pose would be right
					}
					AABB box = b.getBoundingBox();
					AABB client = box.move(round(b.getX()) - b.getX(), round(b.getY()) - b.getY(), round(b.getZ()) - b.getZ());
					if (b.horizontalCollision) {
						wallTicks[0]++;
					}
					if (!b.level().noCollision(b, client.move(0, -0.06, 0))) {
						oldCheckWrong[0]++;
					}
					if (BirdVisualState.somethingUnderFeet(b, client)) {
						wrong[0]++;
					}
				}
				if (t[0] == 1200) {
					helper.assertTrue(wallTicks[0] > 50, "birds should have flown along the walls (" + wallTicks[0] + " ticks)");
					helper.assertValueEqual(wrong[0], 0, "flying ticks drawn with the ground pose (the old check: " + oldCheckWrong[0] + ")");
					helper.succeed();
				}
			});
		});
	}

	private static double round(final double v) {
		return Math.round(v * 4096.0) / 4096.0;
	}
}
