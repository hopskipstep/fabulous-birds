package com.example.fabulousbirds;

import com.example.fabulousbirds.net.BirdSync;
import com.example.fabulousbirds.world.BirdLevelData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Per-tick and on-hurt hooks shared by every bird (called from ParrotMixin and Songbird). */
public final class BirdHooks {
	private BirdHooks() {
	}

	/** End of the bird's aiStep, both sides. */
	public static void afterAiStep(final Mob bird) {
		if (!(bird instanceof FabulousBird fb)) {
			return;
		}
		if (bird.level().isClientSide()) {
			fb.fabulousbirds$visual().clientTick(bird);
		} else if (bird.level() instanceof ServerLevel level && fb.fabulousbirds$flight() != null) {
			BirdLevelData.get(level).flocks.report(bird, level.getGameTime());
			BirdSync.afterTick(bird);
		}
	}

	/** Getting hurt startles the bird and the birds around it (the alarm spreads in a wave, see StartleQueue). */
	public static void afterHurt(final Mob bird, final ServerLevel level, final DamageSource source) {
		if (!(bird instanceof FabulousBird fb) || fb.fabulousbirds$flight() == null || !bird.isAlive()) {
			return;
		}
		Entity attacker = source.getEntity();
		Vec3 threat = attacker != null ? attacker.position() : (source.getSourcePosition() != null ? source.getSourcePosition() : bird.position());
		BirdLevelData data = BirdLevelData.get(level);
		data.startles.startle(bird, threat, level.getGameTime(), data.flocks.birds());
	}
}
