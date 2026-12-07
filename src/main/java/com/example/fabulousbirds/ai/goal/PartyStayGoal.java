package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.phys.Vec3;

/** Music! A party parrot lands where it is and dances (vanilla PARTY pose) instead of flying off. */
public class PartyStayGoal extends BirdGoal {
	private final Parrot parrot;
	public PartyStayGoal(final Parrot bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
		this.parrot = bird;
	}

	@Override
	public boolean canUse() {
		return !this.blocked() && this.parrot.isPartyParrot();
	}

	@Override
	public boolean canContinueToUse() {
		return this.parrot.isPartyParrot();
	}

	@Override
	public void start() {
		this.claimMovement();
		if (this.flight().airborne()) {
			Vec3 pos = this.parrot.position();
			Vec3 spot = Spots.standableBelow(this.parrot.level(), pos.x, pos.y, pos.z, 6);
			if (spot != null) {
				this.flight().landAt(this, spot, Urgency.CALM);
			}
		}
	}
}
