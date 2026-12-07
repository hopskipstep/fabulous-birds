package com.example.fabulousbirds.test;

import static com.example.fabulousbirds.test.BirdTestRig.brain;
import static com.example.fabulousbirds.test.BirdTestRig.flight;

import com.example.fabulousbirds.ai.goal.SeedEatingGoal;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.mixin.MobAccessor;
import com.example.fabulousbirds.world.BirdLevelData;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Birds fly to seeds lying on the ground and peck them up; alarms still send them off. */
public class SeedEatingGameTest {
	private static ItemEntity dropSeeds(final GameTestHelper helper, final double x, final double y, final double z, final Item item, final int count) {
		Vec3 pos = helper.absoluteVec(new Vec3(x, y, z));
		ItemEntity entity = new ItemEntity(helper.getLevel(), pos.x, pos.y, pos.z, new ItemStack(item, count), 0, 0, 0);
		entity.setPickUpDelay(32767); // nothing else may take them
		helper.getLevel().addFreshEntity(entity);
		return entity;
	}

	private static boolean eating(final Mob bird) {
		return ((MobAccessor) bird).fabulousbirds$goalSelector().getAvailableGoals().stream()
			.anyMatch(g -> g.isRunning() && g.getGoal() instanceof SeedEatingGoal);
	}

	@GameTest
	public void everySeedIsBirdFood(final GameTestHelper helper) {
		for (Item seed : List.of(Items.WHEAT_SEEDS, Items.MELON_SEEDS, Items.PUMPKIN_SEEDS, Items.BEETROOT_SEEDS, Items.TORCHFLOWER_SEEDS,
			Items.PITCHER_POD)) {
			helper.assertTrue(new ItemStack(seed).is(SeedEatingGoal.BIRD_FOOD), seed + " should be bird food");
		}
		helper.assertFalse(new ItemStack(Items.WHEAT).is(SeedEatingGoal.BIRD_FOOD), "wheat itself is not a seed");
		helper.succeed();
	}

	/**
	 * A songbird six blocks away flies over, lands by the seeds and eats a meal (three) of them. (In the test world
	 * neighbouring tests can be within reach, so the seeds go down first and the bird comes once they lie there.)
	 */
	@GameTest(maxTicks = 900)
	public void songbirdFliesToSeedsAndEatsThem(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			ItemEntity seeds = dropSeeds(helper, 10.5, 13.2, 4.5, Items.WHEAT_SEEDS, 5);
			Songbird[] holder = {null};
			boolean[] flew = {false};
			helper.startSequence().thenIdle(15).thenExecute(() -> {
				holder[0] = BirdTestRig.wildSongbird(helper, 4.5, 13, 4.5);
				brain(holder[0]).phaseOverride = RoutineClock.Phase.DAY;
				brain(holder[0]).flockExcluded = true;
			});
			helper.onEachTick(() -> flew[0] |= holder[0] != null && flight(holder[0]).airborne() && eating(holder[0]));
			helper.succeedWhen(() -> {
				Songbird bird = holder[0];
				helper.assertTrue(bird != null, "the songbird should be there");
				helper.assertTrue(flew[0], "the songbird should fly over to the seeds");
				helper.assertValueEqual(brain(bird).seedsEaten, 3, "seeds eaten (one meal)");
				// (Other tests' free-running birds sometimes find the rest, so only "at most two left" is certain.)
				helper.assertTrue(!seeds.isAlive() || seeds.getItem().getCount() <= 2, "at most two seeds should be left");
				bird.discard();
				seeds.discard();
			});
		});
	}

	/** A parrot close by walks over and pecks up melon seeds; it eats them all if there are fewer than a meal. */
	@GameTest(maxTicks = 700)
	public void parrotEatsMelonSeeds(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			ItemEntity seeds = dropSeeds(helper, 6.5, 13.2, 5.5, Items.MELON_SEEDS, 2);
			Parrot[] holder = {null};
			helper.startSequence().thenIdle(15).thenExecute(() -> {
				holder[0] = BirdTestRig.wildBird(helper, 4.5, 13, 4.5);
				brain(holder[0]).phaseOverride = RoutineClock.Phase.DAY;
				brain(holder[0]).flockExcluded = true;
			});
			helper.succeedWhen(() -> {
				Parrot parrot = holder[0];
				helper.assertTrue(parrot != null, "the parrot should be there");
				helper.assertFalse(seeds.isAlive(), "the melon seeds should be eaten");
				helper.assertValueEqual(brain(parrot).seedsEaten, 2, "seeds eaten");
				parrot.discard();
			});
		});
	}

	/** An alarm (what a player coming too close sets off) sends a feeding songbird into the air at once. */
	@GameTest(maxTicks = 900)
	public void alarmInterruptsFeeding(final GameTestHelper helper) {
		BirdTestRig.start(helper, () -> {
			BirdTestRig.bigFloor(helper, 12);
			ItemEntity seeds = dropSeeds(helper, 5.5, 13.2, 4.5, Items.PUMPKIN_SEEDS, 20);
			Songbird[] holder = {null};
			helper.startSequence().thenIdle(15).thenExecute(() -> {
				holder[0] = BirdTestRig.wildSongbird(helper, 4.5, 13, 4.5);
				brain(holder[0]).phaseOverride = RoutineClock.Phase.DAY;
				brain(holder[0]).flockExcluded = true;
			});
			long[] alarmAt = {-1};
			helper.onEachTick(() -> {
				Songbird bird = holder[0];
				if (bird == null) {
					return;
				}
				long now = helper.getLevel().getGameTime();
				if (alarmAt[0] < 0 && brain(bird).seedsEaten >= 1 && eating(bird)) {
					alarmAt[0] = now;
					BirdLevelData data = BirdLevelData.get(helper.getLevel());
					data.startles.startle(bird, bird.position().add(2, 0, 0), now, data.flocks.birds());
				}
			});
			helper.succeedWhen(() -> {
				Songbird bird = holder[0];
				helper.assertTrue(alarmAt[0] >= 0, "the songbird should start eating");
				long since = helper.getLevel().getGameTime() - alarmAt[0];
				helper.assertTrue(since <= 30, "should take off within 30 ticks of the alarm (" + since + ")");
				helper.assertTrue(flight(bird).airborne() && !eating(bird), "should be flying off, not eating");
				helper.assertTrue(seeds.getItem().getCount() > 15, "most seeds should be left");
				bird.discard();
				seeds.discard();
			});
		});
	}
}
