package com.example.fabulousbirds.ai;

import com.example.fabulousbirds.ai.goal.AirborneAwareLookAtPlayerGoal;
import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.ai.goal.BirdFollowOwnerGoal;
import com.example.fabulousbirds.ai.goal.BirdPanicGoal;
import com.example.fabulousbirds.ai.goal.FishingGoal;
import com.example.fabulousbirds.ai.goal.FlockGoal;
import com.example.fabulousbirds.ai.goal.GroundForageGoal;
import com.example.fabulousbirds.ai.goal.OfferingGoal;
import com.example.fabulousbirds.ai.goal.PartyStayGoal;
import com.example.fabulousbirds.ai.goal.PerchGoal;
import com.example.fabulousbirds.ai.goal.PerchIdleGoal;
import com.example.fabulousbirds.ai.goal.RoostGoal;
import com.example.fabulousbirds.ai.goal.SeedEatingGoal;
import com.example.fabulousbirds.ai.goal.ShoreFlightGoal;
import com.example.fabulousbirds.ai.goal.SkyFlockGoal;
import com.example.fabulousbirds.ai.goal.ShoulderLandingGoal;
import com.example.fabulousbirds.ai.goal.SkyFlightGoal;
import com.example.fabulousbirds.ai.goal.SoarGoal;
import com.example.fabulousbirds.ai.goal.StayAlertGoal;
import com.example.fabulousbirds.ai.goal.StealFoodGoal;
import com.example.fabulousbirds.ai.goal.WanderFlightGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowMobGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LandOnOwnersShoulderGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.parrot.Parrot;

/**
 * The parrot's goal list. It replaces vanilla's. Lower numbers win, and equal priorities do not preempt each
 * other.
 *
 * <pre>
 * 0 panic / escape        0 float
 * 1 party (jukebox)
 * 2 sit when ordered      2 shoulder landing (tamed)   2 follow owner (tamed)
 * 2 seeds on the ground (fly over, peck them up; songbirds too, ahead of following the flock)
 * 3 vanilla shoulder mount (on touch)                  3 flock (followers)
 * 4 roost (dusk / night)
 * 5 perch (airborne, nothing to do)
 * 6 perch idle            6 soar                       6 ground forage
 * 7 wander to another tree
 * 8 follow other mobs (vanilla)  8 look at player (perched or slow only)
 * 9 random look around   9 stay alert (in the pause after a rest: checks for players, nothing else)
 * </pre>
 *
 * Looking at a player sits below the idle goals on purpose: those goals check whether a player comes too close, and
 * at priority 1 (vanilla's) the look goal pushed them aside, so a bird watching a player let them walk right up to
 * it. A resting bird watches players from within {@link com.example.fabulousbirds.ai.goal.PerchIdleGoal} instead.
 * In the short pause after a rest none of those goals runs, so {@link com.example.fabulousbirds.ai.goal.StayAlertGoal}
 * keeps the check going there.
 */
public final class BirdGoals {
	private BirdGoals() {
	}

	/** Songbirds: the wild-bird subset (no taming, no jukebox, no soaring). */
	public static void registerSongbird(final Mob bird, final GoalSelector goals) {
		goals.addGoal(0, new BirdPanicGoal(bird));
		goals.addGoal(0, new FloatGoal(bird));
		goals.addGoal(1, new SkyFlockGoal(bird)); // big sky flocks only: the leader roams high and never lands
		goals.addGoal(2, new SeedEatingGoal(bird)); // ahead of the flock: followers go for seeds too
		goals.addGoal(3, new FlockGoal(bird));
		goals.addGoal(4, new RoostGoal(bird));
		goals.addGoal(5, new PerchGoal(bird));
		goals.addGoal(6, new GroundForageGoal(bird)); // before perch idle: a songbird on grass feeds
		goals.addGoal(6, new SkyFlightGoal(bird));
		goals.addGoal(6, new PerchIdleGoal(bird));
		goals.addGoal(7, new WanderFlightGoal(bird));
		goals.addGoal(8, new AirborneAwareLookAtPlayerGoal(bird)); // see the class comment: never above the idle goals
		goals.addGoal(9, new RandomLookAroundGoal(bird));
		goals.addGoal(9, new StayAlertGoal(bird)); // no flags: runs beside the others
	}

	/**
	 * Seagulls: no float goal (they float on the water themselves, see the flight control), no seeds, no sky flights.
	 * Instead: offered fish (2), stealing food from players (3), fishing (4), and getting about along their shore
	 * ({@link ShoreFlightGoal}, 7); they soar too.
	 */
	public static void registerSeagull(final Seagull bird, final GoalSelector goals) {
		goals.addGoal(0, new BirdPanicGoal(bird));
		goals.addGoal(2, new OfferingGoal(bird)); // a fish thrown to it beats everything but fleeing
		goals.addGoal(3, new StealFoodGoal(bird));
		goals.addGoal(3, new FlockGoal(bird));
		goals.addGoal(4, new RoostGoal(bird));
		goals.addGoal(4, new FishingGoal(bird));
		goals.addGoal(5, new PerchGoal(bird));
		goals.addGoal(6, new GroundForageGoal(bird));
		goals.addGoal(6, new SoarGoal(bird));
		goals.addGoal(6, new PerchIdleGoal(bird));
		goals.addGoal(7, new ShoreFlightGoal(bird));
		goals.addGoal(8, new AirborneAwareLookAtPlayerGoal(bird));
		goals.addGoal(9, new RandomLookAroundGoal(bird));
		goals.addGoal(9, new StayAlertGoal(bird)); // no flags: runs beside the others
	}

	/** @return true if the bird goals replaced the vanilla ones. */
	public static boolean register(final Parrot parrot, final GoalSelector goals) {
		goals.addGoal(0, new BirdPanicGoal(parrot));
		goals.addGoal(0, new FloatGoal(parrot));
		goals.addGoal(1, new PartyStayGoal(parrot));
		goals.addGoal(2, new SitWhenOrderedToGoal(parrot));
		goals.addGoal(2, new ShoulderLandingGoal(parrot));
		goals.addGoal(2, new BirdFollowOwnerGoal(parrot));
		goals.addGoal(2, new SeedEatingGoal(parrot));
		goals.addGoal(3, new LandOnOwnersShoulderGoal(parrot));
		goals.addGoal(3, new FlockGoal(parrot));
		goals.addGoal(4, new RoostGoal(parrot));
		goals.addGoal(5, new PerchGoal(parrot));
		goals.addGoal(6, new PerchIdleGoal(parrot));
		goals.addGoal(6, new SoarGoal(parrot));
		goals.addGoal(6, new GroundForageGoal(parrot));
		goals.addGoal(7, new WanderFlightGoal(parrot));
		goals.addGoal(8, new AirborneAwareLookAtPlayerGoal(parrot));
		goals.addGoal(8, new FollowMobGoal(parrot, 1.0, 3.0F, 7.0F));
		goals.addGoal(9, new RandomLookAroundGoal(parrot));
		goals.addGoal(9, new StayAlertGoal(parrot)); // no flags: runs beside the others
		return true;
	}
}
