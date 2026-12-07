package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.BirdFlightControl.PlungeStage;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.fish.Salmon;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fishing, now and then by day: the gull circles over the water near its shore, 8–14 blocks up, watching for a cod
 * or salmon (entity tag {@code fabulousbirds:seagull_prey}) close enough to the surface ({@code seagulls.max_fish_depth}).
 * Once it spots one it plunge-dives, chases it under water for a moment, comes up with it in its beak, floats a
 * few seconds and swallows it. A miss: one more try, then back to circling. A gull that just ate doesn't fish for
 * a few minutes ({@code seagulls.meal_cooldown}).
 */
public class FishingGoal extends BirdGoal {
	public static final TagKey<EntityType<?>> PREY = TagKey.create(Registries.ENTITY_TYPE, FabulousBirds.id("seagull_prey"));
	private static final int SEARCH_TICKS = 900;
	private static final double SCAN_RADIUS = 24;

	private enum Stage { SEARCH, DIVE, EAT }

	private final Seagull gull;
	private Stage stage = Stage.SEARCH;
	private long stageUntil;
	private long until;
	private @Nullable Entity fish;
	private int dives;
	private Vec3 circleCentre = Vec3.ZERO;
	private int scanTicks;

	public FishingGoal(final Seagull gull) {
		super(gull, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		this.gull = gull;
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().seagulls.fishing || this.brain().isFollower(this.bird) || this.gull.holdsSomething()) {
			return false;
		}
		long now = this.now();
		if (now < this.gull.nextFishingCheck || now < this.gull.mealCooldownUntil) {
			return false;
		}
		// A resting gull isn't pulled away to fish: only in the short window after a rest, or when flying about idly.
		Object owner = this.flight().intentOwner();
		boolean free = this.flight().landed() ? now < this.brain().idleCooldownUntil
			: this.flight().airborne() && (owner == null || owner == BirdFlightControl.AUTO);
		if (!free) {
			return false;
		}
		this.gull.nextFishingCheck = now + this.randomBetween(1200, 3000);
		if (this.phase() != RoutineClock.Phase.DAY || this.level().isRaining() || this.flight().stamina() < 0.4 || this.airTrafficFull()
			|| !this.playerNearby()) {
			return false;
		}
		Vec3 water = Spots.openWater(this.level(), this.bird.position(), 16, this.bird.getRandom(), 16);
		if (water == null || water.distanceTo(this.gull.homeCentre()) > Seagull.HOME_RANGE) {
			return false;
		}
		this.circleCentre = water;
		return true;
	}

	/** The dive follows the fish tick by tick. */
	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.release(this.bird);
		this.until = this.now() + SEARCH_TICKS + 1500;
		this.dives = 0;
		this.fish = null;
		this.search();
	}

	private void search() {
		this.stage = Stage.SEARCH;
		this.stageUntil = this.now() + SEARCH_TICKS;
		double radius = 8 + this.bird.getRandom().nextDouble() * 4;
		Vec3 centre = this.circleCentre.add(0, this.randomBetween(8, 14), 0);
		this.flight().orbit(this, centre, radius, this.bird.getRandom().nextBoolean(), false, centre.y);
	}

	@Override
	public boolean canContinueToUse() {
		if (this.now() >= this.until || this.phase() != RoutineClock.Phase.DAY) {
			return false;
		}
		return switch (this.stage) {
			case SEARCH -> this.now() < this.stageUntil;
			case DIVE -> true;
			case EAT -> this.gull.holdsSomething();
		};
	}

	@Override
	public void tick() {
		switch (this.stage) {
			case SEARCH -> this.tickSearch();
			case DIVE -> this.tickDive();
			case EAT -> this.tickEat();
		}
	}

	private void tickSearch() {
		if (this.flight().status(this) != IntentStatus.ACTIVE) {
			this.search(); // the circle got interrupted (landed, a failed dive): pick it up again
			return;
		}
		if (++this.scanTicks % 5 != 0 || !this.flight().airborne()) {
			return;
		}
		Entity spotted = this.spotFish();
		if (spotted != null) {
			this.fish = spotted;
			this.stage = Stage.DIVE;
			if (this.dives == 0) {
				this.gull.trill(); // spotted a fish (a second try after a miss goes in without it)
			}
			this.dives++;
			this.flight().plunge(this, spotted.position());
		}
	}

	/** The nearest prey fish below, close enough to the surface and with nothing solid above it. */
	private @Nullable Entity spotFish() {
		Vec3 pos = this.bird.position();
		int maxDepth = this.cfg().seagulls.maxFishDepth;
		AABB box = new AABB(pos.x - SCAN_RADIUS, pos.y - 30, pos.z - SCAN_RADIUS, pos.x + SCAN_RADIUS, pos.y, pos.z + SCAN_RADIUS);
		List<Entity> fish = this.level().getEntities((Entity) null, box, e -> e.isAlive() && e.getType().builtInRegistryHolder().is(PREY) && e.isInWater());
		Entity best = null;
		double bestDist = Double.MAX_VALUE;
		for (Entity f : fish) {
			if (!visibleFromAbove(f, maxDepth)) {
				continue;
			}
			double d = f.position().distanceToSqr(pos);
			if (d < bestDist) {
				bestDist = d;
				best = f;
			}
		}
		return best;
	}

	/** Within {@code maxDepth} of the surface, the water above it open to the sky (seagrass and kelp don't block). */
	public static boolean visibleFromAbove(final Entity fish, final int maxDepth) {
		Vec3 surface = Spots.waterSurface(fish.level(), fish.getX(), fish.getZ());
		if (surface == null || surface.y - fish.getY() > maxDepth) {
			return false;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(fish.getBlockX(), fish.getBlockY(), fish.getBlockZ());
		while (pos.getY() < surface.y) {
			if (!fish.level().getBlockState(pos).getCollisionShape(fish.level(), pos).isEmpty()) {
				return false;
			}
			pos.move(0, 1, 0);
		}
		return true;
	}

	private void tickDive() {
		BirdFlightControl flight = this.flight();
		Entity f = this.fish;
		IntentStatus status = flight.status(this);
		if (status != IntentStatus.ACTIVE) {
			if (this.gull.holdsSomething()) {
				this.stage = Stage.EAT;
				this.stageUntil = this.now() + this.randomBetween(40, 80);
				this.flight().clearIntent(this);
			} else if (this.dives < 2) {
				this.search(); // missed: back up and look again
			} else {
				this.until = this.now(); // give up for now
			}
			return;
		}
		if (f == null || !f.isAlive()) {
			flight.surface();
			return;
		}
		PlungeStage stage = flight.plungeStage();
		if (stage == PlungeStage.UNDER) {
			Vec3 mouth = this.bird.position().add(0, 0.3, 0);
			Vec3 body = f.position().add(0, f.getBbHeight() * 0.5, 0);
			if (mouth.distanceTo(body) < 0.9) {
				this.catchFish(f);
				flight.surface();
				return;
			}
			flight.plunge(this, body);
		} else if (stage == PlungeStage.DIVE) {
			// Lead the fish: where it will be when the gull hits the water.
			double t = Math.min(20, this.bird.position().distanceTo(f.position()) / 0.45);
			Vec3 lead = f.getDeltaMovement().scale(t);
			if (lead.length() > 3) {
				lead = lead.normalize().scale(3);
			}
			flight.plunge(this, f.position().add(lead));
		} else {
			flight.plunge(this, f.position());
		}
	}

	private void catchFish(final Entity f) {
		ItemStack catchItem = new ItemStack(f instanceof Salmon ? Items.SALMON : Items.COD);
		this.level().sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE, f.getX(), f.getY() + 0.2, f.getZ(), 8, 0.15, 0.1, 0.15, 0.05);
		f.discard();
		this.gull.hold(catchItem);
		this.bird.playSound(SoundEvents.FISH_SWIM, 0.4F, 1.4F);
		this.fish = null;
	}

	private void tickEat() {
		// Float (or stand) with the catch for a moment, head up, then down it goes.
		Vec3 look = this.bird.position().add(this.bird.getLookAngle().scale(3)).add(0, 1.5, 0);
		this.bird.getLookControl().setLookAt(look.x, look.y, look.z, 10.0F, 20.0F);
		if (this.checkPlayerStartle()) {
			this.until = this.now(); // flies off with it; it will eat it where it lands (Seagull.aiStep)
			return;
		}
		if (this.now() >= this.stageUntil && this.flight().landed()) {
			this.gull.eatHeldItem();
			this.until = this.now();
		}
	}

	@Override
	public void stop() {
		super.stop();
		this.fish = null;
		this.gull.nextFishingCheck = Math.max(this.gull.nextFishingCheck, this.now() + 600);
	}
}
