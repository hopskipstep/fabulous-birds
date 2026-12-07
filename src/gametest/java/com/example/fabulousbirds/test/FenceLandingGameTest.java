package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.TEST;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.Spots;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Landings on fence posts and walls from all sorts of starts: 30 per species (a fence post and a wall a block up, a
 * fence two blocks up; from the ground 3, 6 and 10 blocks away and from the air 10 and 16 blocks out; two directions).
 * No bird may bump into the side of the post or end up on its feet beside it below the top (birds sank before their
 * body was well over a 4-pixel post, and slipped past the edge or off it; gulls walked into posts a block up), and
 * all must end on top (a bird ordered to land while flying away from the post used to start its final glide at once,
 * circle down far out, run out of time just short of the post and go around until it gave up).
 */
public class FenceLandingGameTest {
	private static final String[] BLOCKS = {"fence", "wall", "tall fence"};
	private static final String[] STARTS = {"ground 3", "ground 6", "ground 10", "air low 10", "air high 16"};

	@GameTest(maxTicks = 1600, padding = 64, skyAccess = true)
	public void parrotsLandOnPostsCleanly(final GameTestHelper helper) {
		run(helper, 0);
	}

	@GameTest(maxTicks = 1600, padding = 64, skyAccess = true)
	public void songbirdsLandOnPostsCleanly(final GameTestHelper helper) {
		run(helper, 1);
	}

	@GameTest(maxTicks = 1600, padding = 64, skyAccess = true)
	public void seagullsLandOnPostsCleanly(final GameTestHelper helper) {
		run(helper, 2);
	}

	/**
	 * A point it can never get to (inside a closed glass box): the bird tries, flutters once, and gives up. It used
	 * to retry the flutter every 50 ticks, each time winding the no-progress clock back, and so never gave up.
	 */
	@GameTest(maxTicks = 800, padding = 32, skyAccess = true)
	public void birdGivesUpOnAPlaceItCannotReach(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.floor(helper, 12, 12);
			for (int x = 4; x <= 8; x++) {
				for (int y = 13; y <= 17; y++) {
					for (int z = 4; z <= 8; z++) {
						boolean shell = x == 4 || x == 8 || y == 13 || y == 17 || z == 4 || z == 8;
						helper.setBlock(x, y, z, shell ? Blocks.GLASS : Blocks.AIR);
					}
				}
			}
			Mob bird = BirdTestRig.songbird(helper, 6.5, 18, -8.5);
			BirdFlightControl f = flight(bird);
			f.forceState(FlightMode.FLAP, 0.22, 0, 0);
			f.flyTo(TEST, BirdTestRig.abs(helper, 6.5, 15, 6.5), Urgency.NORMAL);
			int[] ticks = {0};
			helper.onEachTick(() -> ticks[0]++);
			helper.succeedWhen(() -> {
				helper.assertTrue(f.status(TEST) == IntentStatus.FAILED, "should give up, still " + f.status(TEST) + ": " + f.describe());
				helper.assertTrue(ticks[0] < 600, "gave up only after " + ticks[0] + " ticks");
				bird.discard();
			});
		});
	}

	private record Case(Mob bird, String name, Vec3 spot, String[] trouble) {
	}

	private static void run(final GameTestHelper helper, final int species) {
		BirdTestRig.startWide(helper, () -> { // 30 landing sites out to 28 blocks from the centre
			for (int x = -34; x < 46; x++) {
				for (int z = -34; z < 46; z++) {
					helper.setBlock(x, 12, z, Blocks.STONE);
				}
			}
			List<Case> cases = new ArrayList<>();
			for (int n = 0; n < 30; n++) {
				int b = n / 10;
				int st = n / 2 % 5;
				int gx = -28 + 12 * (n % 6);
				int gz = -28 + 12 * (n / 6);
				var block = b == 1 ? Blocks.COBBLESTONE_WALL : Blocks.OAK_FENCE;
				helper.setBlock(gx, 13, gz, block);
				int topY = 13;
				if (b == 2) {
					helper.setBlock(gx, 14, gz, block);
					topY = 14;
				}
				double ang = Math.toRadians(n % 2 == 0 ? 20 : 200);
				double dist = switch (st) { case 0 -> 3; case 1 -> 6; case 2, 3 -> 10; default -> 16; };
				double y = switch (st) { case 3 -> topY + 3; case 4 -> topY + 9; default -> 13; };
				double sx = gx + 0.5 + Math.cos(ang) * dist;
				double sz = gz + 0.5 + Math.sin(ang) * dist;
				Mob bird = switch (species) {
					case 0 -> BirdTestRig.bird(helper, sx, y, sz);
					case 1 -> BirdTestRig.songbird(helper, sx, y, sz);
					default -> BirdTestRig.seagull(helper, sx, y, sz);
				};
				if (st >= 3) {
					flight(bird).forceState(FlightMode.FLAP, 0.24, 0, Math.atan2(-(gx + 0.5 - sx), gz + 0.5 - sz));
				}
				String name = BLOCKS[b] + ", " + STARTS[st] + (n % 2 == 0 ? "" : " (other side)");
				cases.add(new Case(bird, name, Spots.topOf(helper.getLevel(), helper.absolutePos(new BlockPos(gx, topY, gz))), new String[1]));
			}
			helper.startSequence().thenIdle(20).thenExecute(() -> {
				for (Case c : cases) {
					flight(c.bird).landAt(TEST, c.spot, Urgency.NORMAL);
				}
			}).thenExecute(() -> helper.onEachTick(() -> {
				for (Case c : cases) {
					BirdFlightControl f = flight(c.bird);
					Vec3 p = c.bird.position();
					double dh = Math.hypot(p.x - c.spot.x, p.z - c.spot.z);
					double dy = p.y - c.spot.y;
					boolean bumping = c.bird.horizontalCollision && f.mode() != FlightMode.GROUNDED;
					boolean slipping = f.mode() == FlightMode.GROUNDED && dy > -0.9;
					if (c.trouble[0] == null && f.status(TEST) == IntentStatus.ACTIVE && dh < 1 && dy < -0.02 && (bumping || slipping)) {
						c.trouble[0] = String.format("%s (dh %.2f, dy %.2f, %s)", bumping ? "bumped into the side" : "stood below the top beside the post (slipped off it or walked into it)", dh, dy, f.mode());
					}
				}
			})).thenIdle(1300).thenExecute(() -> {
				int landed = 0;
				for (Case c : cases) {
					helper.assertTrue(c.trouble[0] == null, c.name + ": " + c.trouble[0]);
					Vec3 p = c.bird.position();
					if (flight(c.bird).status(TEST) == IntentStatus.DONE && Math.abs(p.y - c.spot.y) < 0.05
						&& Math.hypot(p.x - c.spot.x, p.z - c.spot.z) < 0.45) {
						landed++;
					}
				}
				helper.assertTrue(landed == 30, "only " + landed + " of 30 ended on top");
				cases.forEach(c -> c.bird.discard());
			}).thenSucceed();
		});
	}
}
