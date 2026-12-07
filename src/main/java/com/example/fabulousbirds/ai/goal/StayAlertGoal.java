package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.mixin.MobAccessor;
import java.util.EnumSet;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;

/**
 * Keeps a bird watchful in the short pause after a rest (perching, foraging, eating seeds), in which the take-off and
 * foraging goals get their chance to start. The goals that check for players have all stopped then, so a bird that
 * stayed put let a player walk right up to it. This one only checks for players: it has no flags, so it never stands
 * in another goal's way, and it keeps out while any goal moves the bird (an offering, roosting, a flight), so those
 * decide for themselves whether a player close by matters.
 */
public class StayAlertGoal extends BirdGoal {
	public StayAlertGoal(final Mob bird) {
		super(bird, EnumSet.noneOf(Goal.Flag.class));
	}

	@Override
	public boolean canUse() {
		return !this.blocked() && this.flight().landed() && this.now() < this.brain().idleCooldownUntil && !this.anotherGoalMovesIt();
	}

	@Override
	public boolean canContinueToUse() {
		return this.canUse();
	}

	@Override
	public void tick() {
		this.checkPlayerStartle();
	}

	/** Vanilla's random look-around claims MOVE as well, though it only turns the head: that one doesn't count. */
	private boolean anotherGoalMovesIt() {
		for (WrappedGoal goal : ((MobAccessor) this.bird).fabulousbirds$goalSelector().getAvailableGoals()) {
			if (goal.isRunning() && goal.getGoal() != this && goal.getFlags().contains(Goal.Flag.MOVE)
				&& !(goal.getGoal() instanceof RandomLookAroundGoal)) {
				return true;
			}
		}
		return false;
	}
}
