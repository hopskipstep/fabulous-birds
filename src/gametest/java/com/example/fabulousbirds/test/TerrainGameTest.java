package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Uneven ground, as in a generated world: a slope of 1-block steps up to a 2-block cliff. Seagulls walk up and down
 * the steps (they used to walk into a step and push against it, and then jumped straight up and down beside it), give
 * up quickly on a cliff they can't get up on foot, and every bird takes off from right beside a step or the cliff
 * toward a spot up behind it (they used to press against the face, barely climbing, until they gave up).
 */
public class TerrainGameTest {
	private enum Expect { ARRIVE, GIVE_UP }

	private record Case(Mob bird, String name, Vec3 target, int limit, Expect expect, int[] doneAt) {
	}

	/** Ground top (the y a bird stands at) along x: 13 below x 6, then steps to 14 and 15, and a cliff up to 17 at x 12. */
	private static int ground(final double x) {
		return x < 6 ? 13 : x < 9 ? 14 : x < 12 ? 15 : 17;
	}

	@GameTest(maxTicks = 600, padding = 64, skyAccess = true)
	public void birdsGetAboutOnStepsAndCliffs(final GameTestHelper helper) {
		BirdTestRig.startWide(helper, () -> { // the lanes reach out to the outermost forced chunks
			for (int x = -6; x < 24; x++) {
				int top = ground(x + 0.5) - 1;
				for (int z = -36; z < 32; z++) {
					for (int y = 10; y <= top; y++) {
						helper.setBlock(x, y, z, y == top ? Blocks.SAND : Blocks.STONE);
					}
				}
			}
			List<Case> cases = new ArrayList<>();
			// species, start x, target x (z offset), walk?, time limit, expectation, name
			Object[][] rows = {
				{2, 2.5, 7.5, 0.0, true, 120, Expect.ARRIVE, "walks up a step"},
				{2, 2.5, 10.5, 0.0, true, 200, Expect.ARRIVE, "walks up two steps"},
				{2, 10.5, 2.5, 0.0, true, 200, Expect.ARRIVE, "walks down two steps"},
				{2, 10.5, 14.5, 0.0, true, 60, Expect.GIVE_UP, "walks into the cliff"},
				{2, 4.5, 7.5, 0.0, false, 120, Expect.ARRIVE, "lands a step up"},
				{2, 5.7, 16.5, 0.0, false, 200, Expect.ARRIVE, "takes off beside a step"},
				{2, 11.7, 18.5, 1.0, false, 200, Expect.ARRIVE, "takes off beside the cliff"},
				{2, 11.6, 14.5, 0.0, false, 200, Expect.ARRIVE, "takes off beside the cliff, spot just behind"},
				{1, 4.5, 7.5, 0.0, false, 120, Expect.ARRIVE, "lands a step up"},
				{1, 5.7, 16.5, 0.0, false, 200, Expect.ARRIVE, "takes off beside a step"},
				{1, 11.7, 18.5, 1.0, false, 200, Expect.ARRIVE, "takes off beside the cliff"},
				{1, 11.6, 14.5, 0.0, false, 200, Expect.ARRIVE, "takes off beside the cliff, spot just behind"},
				{0, 4.5, 7.5, 0.0, false, 120, Expect.ARRIVE, "lands a step up"},
				{0, 5.7, 16.5, 0.0, false, 200, Expect.ARRIVE, "takes off beside a step"},
				{0, 11.7, 18.5, 1.0, false, 200, Expect.ARRIVE, "takes off beside the cliff"},
				{0, 11.6, 14.5, 0.0, false, 200, Expect.ARRIVE, "takes off beside the cliff, spot just behind"},
			};
			for (int i = 0; i < rows.length; i++) {
				Object[] r = rows[i];
				double z = -34 + 4 * i + 0.5;
				double bx = (double) r[1];
				double tx = (double) r[2];
				Mob bird = switch ((int) r[0]) {
					case 0 -> BirdTestRig.bird(helper, bx, ground(bx), z);
					case 1 -> BirdTestRig.songbird(helper, bx, ground(bx), z);
					default -> BirdTestRig.seagull(helper, bx, ground(bx), z);
				};
				Vec3 target = helper.absoluteVec(new Vec3(tx, ground(tx), z + (double) r[3]));
				if ((boolean) r[4]) {
					flight(bird).walkTo(TEST, target, 0.7);
				} else {
					flight(bird).landAt(TEST, target, Urgency.NORMAL);
				}
				cases.add(new Case(bird, bird.getType().toShortString() + " " + r[7], target, (int) r[5], (Expect) r[6], new int[] {-1}));
			}
			int[] tick = {0};
			helper.onEachTick(() -> {
				tick[0]++;
				for (Case c : cases) {
					if (c.doneAt[0] < 0 && flight(c.bird).status(TEST) != IntentStatus.ACTIVE) {
						c.doneAt[0] = tick[0];
					}
				}
			});
			helper.succeedWhen(() -> {
				for (Case c : cases) {
					IntentStatus status = flight(c.bird).status(TEST);
					helper.assertTrue(c.doneAt[0] >= 0, c.name + ": still at it: " + flight(c.bird).describe());
					helper.assertTrue(c.doneAt[0] <= c.limit, c.name + ": took " + c.doneAt[0] + " ticks (limit " + c.limit + ")");
					if (c.expect == Expect.ARRIVE) {
						helper.assertTrue(status == IntentStatus.DONE && c.bird.position().distanceTo(c.target) < 1.0,
							c.name + ": should have got there, " + status + " at " + c.bird.position().subtract(c.target));
					} else {
						helper.assertTrue(status == IntentStatus.FAILED, c.name + ": should have given up, " + status);
					}
				}
				cases.forEach(c -> c.bird.discard());
			});
		});
	}
}
