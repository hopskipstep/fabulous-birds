package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.entity.Songbird;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Seeds lying on the ground (item tag {@code fabulousbirds:bird_food}: all vanilla seeds plus {@code #c:seeds})
 * draw birds in. A bird that notices some flies over and lands next to them (or hops/walks over when it is
 * already close), then pecks them up one by one until it has eaten its fill. Wild birds stay watchful: a player
 * who comes too close still startles the bird and its flock, and seeds right next to a player are left alone.
 */
public class SeedEatingGoal extends BirdGoal {
	public static final TagKey<Item> BIRD_FOOD = TagKey.create(Registries.ITEM, FabulousBirds.id("bird_food"));

	private enum Phase { FLY, GROUND }

	/** Close enough to peck, blocks (horizontal, from the bird's feet to the seed). */
	private static final double PECK_REACH = 0.45;

	private @Nullable ItemEntity seed;
	private Phase phase = Phase.FLY;
	private long until;
	private int approaches;
	private int hopCooldown;
	private int peckPhase;
	private int pecksForThisSeed;

	public SeedEatingGoal(final Mob bird) {
		super(bird, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP, Goal.Flag.LOOK));
	}

	private FabulousBirdsConfig.Seeds seedCfg() {
		return this.cfg().seeds;
	}

	@Override
	public boolean canUse() {
		BirdBrain brain = this.brain();
		if (this.blocked() || !this.cfg().allBirds.seedEating || Birds.orderedToSit(this.bird) || this.now() < brain.nextSeedCheck) {
			return false;
		}
		brain.nextSeedCheck = this.now() + 20 + this.bird.getRandom().nextInt(6);
		if (this.phase() != RoutineClock.Phase.DAY || !this.ownerAllows(12)) {
			return false;
		}
		this.seed = this.findSeed(this.seedCfg().searchRadius);
		return this.seed != null;
	}

	/** A tamed parrot only goes for seeds near its owner (it should not lose them). */
	private boolean ownerAllows(final double range) {
		if (!Birds.isTame(this.bird)) {
			return true;
		}
		LivingEntity owner = Birds.owner(this.bird);
		return owner == null || owner.distanceToSqr(this.bird) < range * range;
	}

	private @Nullable ItemEntity findSeed(final double radius) {
		BirdBrain brain = this.brain();
		double down = Math.max(4, radius * 0.75);
		AABB box = new AABB(this.bird.getX() - radius, this.bird.getY() - down, this.bird.getZ() - radius,
			this.bird.getX() + radius, this.bird.getY() + 6, this.bird.getZ() + radius);
		List<ItemEntity> items = this.level().getEntitiesOfClass(ItemEntity.class, box, item -> item.isAlive() && item.onGround()
			&& item.getItem().is(BIRD_FOOD)
			&& !(item.getUUID().equals(brain.unreachableSeed) && this.now() < brain.unreachableSeedUntil));
		ItemEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (ItemEntity item : items) {
			double d = item.distanceToSqr(this.bird);
			if (d < bestDist && !this.playerGuards(item)) {
				best = item;
				bestDist = d;
			}
		}
		return best;
	}

	/** Wild birds leave seeds alone while a player stands right by them (closer still if the player sneaks). */
	private boolean playerGuards(final ItemEntity item) {
		if (Birds.isTame(this.bird) || !this.cfg().allBirds.shyOfPlayers) {
			return false;
		}
		for (Player player : this.level().players()) {
			if (player.isSpectator() || player.isCreative()) {
				continue;
			}
			double range = player.isShiftKeyDown() ? 2.0 : 4.0;
			if (player.distanceToSqr(item) < range * range) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.release(this.bird);
		this.until = this.now() + 900;
		this.approaches = 0;
		this.brain().seedsEaten = this.brain().seedsEaten >= this.seedCfg().perMeal ? 0 : this.brain().seedsEaten;
		this.beginApproach();
	}

	/** On the ground and close: hop or walk over. Otherwise fly over and land next to the seed. */
	private void beginApproach() {
		ItemEntity target = this.seed;
		if (target == null) {
			return;
		}
		this.pecksForThisSeed = 0;
		this.peckPhase = 0;
		Vec3 to = this.standNear(target);
		Vec3 pos = this.bird.position();
		if (this.flight().landed() && horizontal(to.subtract(pos)).length() < 4 && Math.abs(to.y - pos.y) < 1.1) {
			this.phase = Phase.GROUND;
			this.flight().clearIntent(this);
			return;
		}
		this.phase = Phase.FLY;
		this.approaches++;
		this.flight().landAt(this, to, Urgency.NORMAL);
	}

	private Vec3 standNear(final ItemEntity target) {
		Vec3 spot = Spots.standableBelow(this.bird.level(), target.getX(), target.getY() + 0.5, target.getZ(), 3);
		return spot != null ? spot : target.position();
	}

	@Override
	public boolean canContinueToUse() {
		ItemEntity target = this.seed;
		if (target == null || this.now() >= this.until || this.phase() != RoutineClock.Phase.DAY || !this.ownerAllows(16)) {
			return false;
		}
		if (this.phase == Phase.FLY) {
			IntentStatus status = this.flight().status(this);
			return status == IntentStatus.ACTIVE || status == IntentStatus.DONE;
		}
		return true;
	}

	@Override
	public void tick() {
		ItemEntity target = this.seed;
		if (target == null) {
			return;
		}
		if (!target.isAlive() || target.getItem().isEmpty()) {
			// Eaten by another bird or picked up: look for the next one close by.
			this.seed = this.findSeed(Math.min(6, this.seedCfg().searchRadius));
			if (this.seed == null) {
				this.until = this.now();
			} else {
				this.beginApproach();
			}
			return;
		}
		if (this.phase == Phase.FLY) {
			this.tickFlying(target);
		} else {
			this.tickGround(target);
		}
	}

	private void tickFlying(final ItemEntity target) {
		IntentStatus status = this.flight().status(this);
		if (status == IntentStatus.DONE && this.flight().landed()) {
			this.phase = Phase.GROUND;
			this.flight().clearIntent(this);
			return;
		}
		// Seeds can be pushed around; follow them if they moved more than a block.
		Vec3 to = this.standNear(target);
		if (status == IntentStatus.ACTIVE && this.flight().intentTarget().distanceToSqr(to) > 1.0) {
			this.flight().landAt(this, to, Urgency.NORMAL);
		}
	}

	private void tickGround(final ItemEntity target) {
		if (this.checkPlayerStartle()) {
			this.brain().nextSeedCheck = this.now() + 200;
			this.until = this.now();
			return;
		}
		Vec3 pos = this.bird.position();
		Vec3 offset = horizontal(target.position().subtract(pos));
		double dist = offset.length();
		if (dist > 4 || Math.abs(target.getY() - pos.y) > 1.2) {
			if (this.approaches >= 3) {
				this.giveUp(target);
				return;
			}
			this.beginApproach();
			return;
		}
		if (dist > PECK_REACH) {
			this.setPecking(false);
			this.moveCloser(target, offset, dist);
			return;
		}
		this.peck(target, offset);
	}

	/** Songbirds hop over in short two-footed hops; parrots walk. */
	private void moveCloser(final ItemEntity target, final Vec3 offset, final double dist) {
		this.bird.getLookControl().setLookAt(target.getX(), target.getY(), target.getZ(), 30.0F, 40.0F);
		if (!Birds.profile(this.bird).hops()) {
			if (this.flight().status(this) != IntentStatus.ACTIVE || this.flight().intentTarget().distanceToSqr(target.position()) > 0.25) {
				this.flight().walkTo(this, target.position(), 0.6);
			}
			if (this.flight().status(this) == IntentStatus.FAILED) {
				this.failed(target);
			}
			return;
		}
		if (--this.hopCooldown > 0 || !this.bird.onGround()) {
			return;
		}
		Vec3 dir = offset.normalize();
		Vec3 pos = this.bird.position();
		double step = Math.min(0.7, dist);
		Vec3 to = Spots.standableBelow(this.bird.level(), pos.x + dir.x * step, pos.y + 1.0, pos.z + dir.z * step, 2);
		if (to == null || Math.abs(to.y - pos.y) > 1.0) {
			this.giveUp(target); // a wall or a drop in the way
			return;
		}
		float deg = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
		this.bird.setYRot(deg);
		this.bird.yBodyRot = deg;
		this.bird.setYHeadRot(deg);
		this.flight().allowGroundHop(10);
		double forward = 0.13 * Math.min(1.0, step / 0.7);
		this.bird.setDeltaMovement(dir.x * forward, to.y > pos.y + 0.3 ? 0.36 : 0.26, dir.z * forward);
		this.hopCooldown = this.randomBetween(6, 9);
	}

	/** Head down for three ticks, up for two; every few pecks one seed is eaten. */
	private void peck(final ItemEntity target, final Vec3 offset) {
		this.flight().clearIntent(this);
		if (offset.lengthSqr() > 1.0E-4) {
			float deg = (float) Math.toDegrees(Math.atan2(-offset.x, offset.z));
			this.bird.setYRot(deg);
			this.bird.yBodyRot = deg;
		}
		boolean down = this.peckPhase++ % 5 < 3;
		if (this.bird instanceof Songbird) {
			// Songbirds: the client draws rapid pecks; here the bird only faces the seed.
			this.setPecking(true);
			down = true;
		}
		Vec3 at = down ? target.position() : target.position().add(offset.normalize().scale(1.5)).add(0, 0.6, 0);
		this.bird.getLookControl().setLookAt(at.x, at.y, at.z, 40.0F, 80.0F);
		if (this.peckPhase % 5 != 0) {
			return;
		}
		if (++this.pecksForThisSeed < 2 + this.bird.getRandom().nextInt(2)) {
			return;
		}
		this.pecksForThisSeed = 0;
		this.eatOne(target);
	}

	private void eatOne(final ItemEntity target) {
		ItemStack stack = target.getItem();
		Item item = stack.getItem();
		stack.shrink(1);
		if (stack.isEmpty()) {
			target.discard();
		} else {
			target.setItem(stack);
		}
		this.level().sendParticles(new ItemParticleOption(ParticleTypes.ITEM, item), target.getX(), target.getY() + 0.1, target.getZ(),
			4, 0.05, 0.05, 0.05, 0.03);
		if (!this.bird.isSilent()) {
			float volume = this.bird instanceof Songbird ? 0.35F : 0.6F;
			this.bird.playSound(SoundEvents.PARROT_EAT, volume, this.bird.getVoicePitch() * (this.bird instanceof Songbird ? 1.4F : 1.0F));
		}
		BirdBrain brain = this.brain();
		if (++brain.seedsEaten >= this.seedCfg().perMeal) {
			brain.nextSeedCheck = this.now() + this.seedCfg().fullTicks; // full for now
			this.until = this.now();
		}
	}

	private void giveUp(final ItemEntity target) {
		this.brain().unreachableSeed = target.getUUID();
		this.brain().unreachableSeedUntil = this.now() + 600;
		this.until = this.now();
	}

	/** A failed landing or walk: try again shortly, but after three failures on the same seed leave it be for a while. */
	private void failed(final ItemEntity target) {
		BirdBrain brain = this.brain();
		if (!target.getUUID().equals(brain.failedSeed)) {
			brain.failedSeed = target.getUUID();
			brain.seedFailures = 0;
		}
		if (++brain.seedFailures >= 3) {
			brain.seedFailures = 0;
			this.giveUp(target);
		} else {
			this.until = this.now();
		}
	}

	@Override
	public void stop() {
		ItemEntity target = this.seed;
		boolean failedApproach = this.phase == Phase.FLY && target != null && target.isAlive() && this.flight().status(this) == IntentStatus.FAILED;
		if (failedApproach) {
			this.failed(target);
		}
		super.stop();
		this.setPecking(false);
		this.seed = null;
		this.brain().nextSeedCheck = Math.max(this.brain().nextSeedCheck, this.now() + (failedApproach ? 10 : 40));
		this.brain().idleCooldownUntil = this.now() + 60;
	}
}
