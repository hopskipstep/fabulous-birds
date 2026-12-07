package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import com.example.fabulousbirds.world.TreasureFinder;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A fish dropped by a player (item tag {@code fabulousbirds:seagull_offerings}: cooked cod and salmon) is an
 * offering: the nearest gull comes down, takes it and swallows it. If an unopened buried treasure chest lies within
 * {@code seagulls.treasure_radius} blocks, the gull then flies to the ground above it and pecks there, calling and
 * looking back at the player, for up to {@code seagulls.peck_seconds} or until the chest is opened (stepping aside
 * when the player comes to dig). Without treasure it lingers near the player a little, and leaves their food alone for
 * a while.
 */
public class OfferingGoal extends BirdGoal {
	public static final TagKey<Item> OFFERINGS = TagKey.create(Registries.ITEM, FabulousBirds.id("seagull_offerings"));
	private static final double NOTICE_RANGE = 12;
	/** Offered fish a gull is going for, and until when (one gull per fish). */
	private static final Map<UUID, Long> CLAIMED = new HashMap<>();

	private enum Stage { FETCH, EAT, GUIDE, PECK, LINGER }

	private final Seagull gull;
	private @Nullable ItemEntity item;
	private @Nullable Player giver;
	private Stage stage = Stage.FETCH;
	private long until;
	private long stageUntil;
	private boolean moveIssued;
	private @Nullable Vec3 movedTo;
	private @Nullable BlockPos chest;
	private Vec3 spot = Vec3.ZERO;
	private boolean pecking;
	private long boutUntil;

	public OfferingGoal(final Seagull gull) {
		super(gull, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
		this.gull = gull;
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || this.gull.holdsSomething() || !this.every(10) || this.phase() == RoutineClock.Phase.NIGHT) {
			return false;
		}
		long now = this.now();
		List<ItemEntity> items = this.level().getEntitiesOfClass(ItemEntity.class, this.bird.getBoundingBox().inflate(NOTICE_RANGE, 8, NOTICE_RANGE),
			e -> e.isAlive() && e.getItem().is(OFFERINGS) && e.getOwner() instanceof Player && (e.onGround() || e.isInWater()));
		ItemEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (ItemEntity e : items) {
			Long claim = CLAIMED.get(e.getUUID());
			if (claim != null && claim > now) {
				continue;
			}
			double d = e.distanceToSqr(this.bird);
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		if (best == null) {
			return false;
		}
		this.item = best;
		this.giver = (Player) best.getOwner();
		return true;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.release(this.bird);
		com.example.fabulousbirds.Birds.setResting(this.bird, false);
		this.stage = Stage.FETCH;
		this.until = this.now() + 400;
		this.moveIssued = false;
		this.movedTo = null;
		this.chest = null;
		CLAIMED.put(this.item.getUUID(), this.until);
		this.gull.trill(); // spotted the fish the player threw
	}

	@Override
	public boolean canContinueToUse() {
		if (this.now() >= this.until) {
			return false;
		}
		return switch (this.stage) {
			case FETCH -> this.item != null && this.item.isAlive();
			case EAT -> this.gull.holdsSomething();
			case GUIDE, PECK -> this.chest != null && TreasureFinder.stillThere(this.level(), this.chest);
			case LINGER -> true;
		};
	}

	@Override
	public void tick() {
		switch (this.stage) {
			case FETCH -> this.tickFetch();
			case EAT -> this.tickEat();
			case GUIDE -> this.tickGuide();
			case PECK -> this.tickPeck();
			case LINGER -> this.tickLinger();
		}
	}

	/** Go to {@code to}: fly and land if it is more than a few blocks off, walk (or paddle) the last bit. */
	private void moveTo(final Vec3 to, final boolean onWater) {
		BirdFlightControl flight = this.flight();
		boolean moved = this.movedTo == null || this.movedTo.distanceTo(to) > 1.0;
		if (this.moveIssued && !moved && flight.status(this) == IntentStatus.ACTIVE) {
			return;
		}
		double d = this.bird.position().distanceTo(to);
		if (flight.landed() && d < 3.0 && !onWater) {
			flight.walkTo(this, to, 1.0);
		} else {
			flight.landAt(this, to, Urgency.NORMAL);
		}
		this.moveIssued = true;
		this.movedTo = to;
	}

	private void tickFetch() {
		ItemEntity e = this.item;
		Vec3 at = e.position();
		this.bird.getLookControl().setLookAt(at.x, at.y, at.z, 20.0F, 30.0F);
		if (this.bird.position().distanceTo(at) < 0.9 && this.flight().landed()) {
			ItemStack stack = e.getItem();
			this.gull.hold(stack.split(1));
			if (stack.isEmpty()) {
				e.discard();
			} else {
				e.setItem(stack);
			}
			this.bird.playSound(SoundEvents.ITEM_PICKUP, 0.5F, 1.3F);
			this.flight().clearIntent(this);
			this.stage = Stage.EAT;
			this.stageUntil = this.now() + this.randomBetween(20, 35);
			return;
		}
		Vec3 water = Spots.waterSurface(this.level(), at.x, at.z);
		if (water != null && Math.abs(water.y - at.y) < 1.0) {
			this.moveTo(new Vec3(at.x, water.y, at.z), true); // floating fish
		} else {
			Vec3 ground = Spots.standableBelow(this.level(), at.x, at.y + 0.5, at.z, 3);
			this.moveTo(ground != null ? new Vec3(at.x, ground.y, at.z) : at, false);
		}
	}

	private void tickEat() {
		Vec3 look = this.bird.position().add(this.bird.getLookAngle().scale(2)).add(0, 1.5, 0);
		this.bird.getLookControl().setLookAt(look.x, look.y, look.z, 10.0F, 20.0F);
		if (this.now() < this.stageUntil) {
			return;
		}
		this.gull.eatHeldItem();
		this.chest = this.cfg().seagulls.treasureHints
			? TreasureFinder.find(this.level(), this.bird.blockPosition(), this.cfg().seagulls.treasureRadius) : null;
		if (this.chest != null) {
			this.stage = Stage.GUIDE;
			this.until = this.now() + 600;
			this.spot = this.spotAbove(this.chest);
			this.moveIssued = false;
			this.movedTo = null;
		} else {
			this.stage = Stage.LINGER;
			this.until = this.now() + 400;
			this.gull.stealCooldownUntil = Math.max(this.gull.stealCooldownUntil, this.now() + 2400);
		}
	}

	/** Where to stand over the chest: the top of its column (or the water surface there). */
	private Vec3 spotAbove(final BlockPos chest) {
		int top = this.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, chest.getX(), chest.getZ());
		BlockPos surface = new BlockPos(chest.getX(), top - 1, chest.getZ());
		if (this.level().getFluidState(surface).is(FluidTags.WATER)) {
			Vec3 water = Spots.waterSurface(this.level(), chest.getX() + 0.5, chest.getZ() + 0.5);
			if (water != null) {
				return water;
			}
		}
		Vec3 ground = Spots.standableBelow(this.level(), chest.getX() + 0.5, top + 1, chest.getZ() + 0.5, 4);
		return ground != null ? ground : new Vec3(chest.getX() + 0.5, top, chest.getZ() + 0.5);
	}

	private boolean onWaterSpot() {
		Vec3 water = Spots.waterSurface(this.level(), this.spot.x, this.spot.z);
		return water != null && Math.abs(water.y - this.spot.y) < 0.5;
	}

	private void tickGuide() {
		double dh = Math.hypot(this.bird.getX() - this.spot.x, this.bird.getZ() - this.spot.z);
		if (dh < 0.8 && this.flight().landed()) {
			this.flight().clearIntent(this);
			this.stage = Stage.PECK;
			this.until = this.now() + this.cfg().seagulls.peckSeconds * 20L;
			this.boutUntil = 0;
			this.pecking = false;
			return;
		}
		this.moveTo(this.spot, this.onWaterSpot());
	}

	private void tickPeck() {
		long now = this.now();
		Player near = this.level().getNearestPlayer(this.bird, 1.4);
		if (near != null && !near.isSpectator() && this.flight().status(this) != IntentStatus.ACTIVE && this.flight().landed()) {
			this.stepAside(near);
			return;
		}
		if (this.flight().status(this) == IntentStatus.ACTIVE) {
			return; // stepping aside
		}
		if (now >= this.boutUntil) {
			this.pecking = !this.pecking;
			this.boutUntil = now + (this.pecking ? this.randomBetween(30, 70) : this.randomBetween(20, 40));
			if (!this.pecking && !this.bird.isSilent()) {
				this.gull.call(0.9F);
			}
		}
		this.gull.setPecking(this.pecking);
		if (this.pecking) {
			// Facing the spot over the chest (it may have stepped aside), head down.
			this.bird.getLookControl().setLookAt(this.spot.x, this.spot.y - 0.3, this.spot.z, 30.0F, 40.0F);
		} else if (this.giver != null && this.giver.isAlive()) {
			this.bird.getLookControl().setLookAt(this.giver, 20.0F, 30.0F);
		}
	}

	/** Make room for a player who comes to dig: walk a block or so off, keep watching the spot. */
	private void stepAside(final Player player) {
		this.gull.setPecking(false);
		Vec3 pos = this.bird.position();
		Vec3 away = pos.subtract(player.position());
		away = new Vec3(away.x, 0, away.z);
		away = away.lengthSqr() < 1.0E-3 ? new Vec3(1, 0, 0) : away.normalize();
		for (int i = 0; i < 4; i++) {
			double a = Math.atan2(away.z, away.x) + (i - 1.5) * 0.7;
			Vec3 to = Spots.standableBelow(this.level(), pos.x + Math.cos(a) * 1.6, pos.y + 1, pos.z + Math.sin(a) * 1.6, 2);
			if (to != null) {
				this.flight().walkTo(this, to, 1.0);
				return;
			}
		}
	}

	private void tickLinger() {
		Player p = this.giver;
		if (p == null || !p.isAlive() || p.level() != this.bird.level()) {
			this.until = this.now();
			return;
		}
		this.bird.getLookControl().setLookAt(p, 20.0F, 30.0F);
		if (this.flight().landed() && this.flight().status(this) != IntentStatus.ACTIVE && p.distanceTo(this.bird) > 6) {
			Vec3 toward = this.bird.position().add(p.position().subtract(this.bird.position()).normalize().scale(2));
			Vec3 to = Spots.standableBelow(this.level(), toward.x, toward.y + 1, toward.z, 2);
			if (to != null) {
				this.flight().walkTo(this, to, 0.8);
			}
		}
	}

	@Override
	public void stop() {
		super.stop();
		if (this.item != null) {
			CLAIMED.remove(this.item.getUUID());
		}
		this.gull.setPecking(false);
		this.item = null;
		this.giver = null;
		this.chest = null;
	}
}
