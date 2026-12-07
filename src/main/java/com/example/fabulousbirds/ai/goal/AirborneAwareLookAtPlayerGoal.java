package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.flight.BirdFlightControl;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/** Looks at players only while perched or slow; in flight a bird looks where it is going. */
public class AirborneAwareLookAtPlayerGoal extends LookAtPlayerGoal {
	public AirborneAwareLookAtPlayerGoal(final Mob bird) {
		super(bird, Player.class, 8.0F);
	}

	private boolean slow() {
		BirdFlightControl flight = ((FabulousBird) this.mob).fabulousbirds$flight();
		return flight == null || !flight.airborne() || flight.state.speed < 0.12;
	}

	@Override
	public boolean canUse() {
		return this.slow() && super.canUse();
	}

	@Override
	public boolean canContinueToUse() {
		return this.slow() && super.canContinueToUse();
	}
}
