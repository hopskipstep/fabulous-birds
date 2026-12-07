package com.example.fabulousbirds.ai.goal;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.entity.Seagull;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.RoutineClock;
import com.example.fabulousbirds.world.Spots;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Food theft: a survival or adventure player who stands about with food in hand (anything edible except what is in
 * the item tag {@code fabulousbirds:seagull_wont_steal}: golden apples) gets noticed. After a few seconds a gull comes
 * in from behind and above, swoops low past the player's hand, snatches one item and makes off with it, laughing, to
 * the beach or the water, where it swallows it. Afterwards that gull doesn't steal for a while ({@code seagulls.steal_cooldown}).
 * Only one gull goes for a player at a time; putting the food away, or walking off, calls it off.
 */
public class StealFoodGoal extends BirdGoal {
	public static final TagKey<Item> WONT_STEAL = TagKey.create(Registries.ITEM, FabulousBirds.id("seagull_wont_steal"));
	/** Food has to be in hand this long before a gull goes for it, ticks. */
	private static final int NOTICE_TICKS = 60;
	/** Players a gull is after, and until when (one gull per player). */
	private static final Map<UUID, Long> TARGETED = new HashMap<>();

	private enum Stage { APPROACH, SWOOP, ESCAPE, EAT }

	private final Seagull gull;
	private @Nullable Player target;
	private @Nullable UUID noticed;
	private long noticedSince;
	private Stage stage = Stage.APPROACH;
	private long stageUntil;
	private long until;
	private boolean landingIssued;
	/** Tick of the laugh, just after the snatch (0: already laughed or no snatch yet). */
	private long laughAt;

	public StealFoodGoal(final Seagull gull) {
		super(gull, EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		this.gull = gull;
	}

	/** Food a gull would take: edible, and not in {@link #WONT_STEAL}. */
	public static boolean tempting(final ItemStack stack) {
		return !stack.isEmpty() && stack.has(DataComponents.FOOD) && !stack.is(WONT_STEAL);
	}

	private static @Nullable InteractionHand foodHand(final Player player) {
		if (tempting(player.getMainHandItem())) {
			return InteractionHand.MAIN_HAND;
		}
		return tempting(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
	}

	private static boolean victim(final Player player) {
		return player.isAlive() && !player.isCreative() && !player.isSpectator();
	}

	@Override
	public boolean canUse() {
		if (this.blocked() || !this.cfg().seagulls.stealFood || this.gull.holdsSomething() || !this.every(20)) {
			return false;
		}
		long now = this.now();
		if (now < this.gull.stealCooldownUntil || this.phase() != RoutineClock.Phase.DAY || this.airTrafficFull()) {
			return false;
		}
		int range = this.cfg().seagulls.stealRange;
		Player player = this.level().getNearestPlayer(this.bird.getX(), this.bird.getY(), this.bird.getZ(), range,
			e -> e instanceof Player p && victim(p) && foodHand(p) != null);
		if (player == null) {
			this.noticed = null;
			return false;
		}
		if (!player.getUUID().equals(this.noticed)) {
			this.noticed = player.getUUID();
			this.noticedSince = now;
			return false;
		}
		Long taken = TARGETED.get(player.getUUID());
		if (taken != null && taken > now) {
			return false; // another gull is already on its way
		}
		if (now - this.noticedSince < NOTICE_TICKS || this.bird.getRandom().nextInt(7) != 0) {
			return false;
		}
		this.target = player;
		return true;
	}

	@Override
	public void start() {
		this.claimMovement();
		this.data().perches.release(this.bird);
		Birds.setResting(this.bird, false);
		this.stage = Stage.APPROACH;
		this.until = this.now() + 400;
		this.landingIssued = false;
		this.laughAt = 0;
		TARGETED.put(this.target.getUUID(), this.until);
		this.gull.trill(); // going for the player's food
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true; // the snatch is a fast, close pass
	}

	@Override
	public boolean canContinueToUse() {
		if (this.now() >= this.until) {
			return false;
		}
		return switch (this.stage) {
			case APPROACH, SWOOP -> this.target != null && victim(this.target) && foodHand(this.target) != null
				&& this.target.level() == this.bird.level() && this.target.distanceTo(this.bird) < this.cfg().seagulls.stealRange * 1.5;
			case ESCAPE -> this.gull.holdsSomething();
			case EAT -> this.gull.holdsSomething();
		};
	}

	/** Where the food is: a little in front of the player at hand height. */
	private Vec3 hand(final Player player) {
		Vec3 look = player.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0, look.z).normalize();
		return player.position().add(flat.scale(0.4)).add(0, player.getEyeHeight() - 0.5, 0);
	}

	@Override
	public void tick() {
		switch (this.stage) {
			case APPROACH -> this.tickApproach();
			case SWOOP -> this.tickSwoop();
			case ESCAPE -> this.tickEscape();
			case EAT -> this.tickEat();
		}
	}

	private void tickApproach() {
		Player player = this.target;
		Vec3 look = player.getLookAngle();
		Vec3 behind = new Vec3(-look.x, 0, -look.z).normalize();
		// Come round behind the player, a few blocks up, then go in.
		Vec3 start = player.position().add(behind.scale(6)).add(0, 4, 0);
		BirdFlightControl flight = this.flight();
		flight.flyTo(this, start, Urgency.URGENT);
		if (this.bird.position().distanceTo(start) < 3.5 || this.bird.position().distanceTo(player.position()) < 5 && flight.airborne()) {
			this.stage = Stage.SWOOP;
		}
	}

	private void tickSwoop() {
		Player player = this.target;
		Vec3 hand = this.hand(player);
		this.flight().flyTo(this, hand, Urgency.PANIC);
		this.bird.getLookControl().setLookAt(hand.x, hand.y, hand.z, 30.0F, 30.0F);
		if (this.bird.position().add(0, 0.3, 0).distanceTo(hand) < 1.3) {
			this.snatch(player);
		}
	}

	private void snatch(final Player player) {
		InteractionHand hand = foodHand(player);
		if (hand == null) {
			this.until = this.now();
			return;
		}
		ItemStack stack = player.getItemInHand(hand);
		this.gull.hold(stack);
		stack.shrink(1);
		this.bird.playSound(SoundEvents.ITEM_PICKUP, 0.6F, 1.4F);
		this.gull.stealCooldownUntil = this.now() + this.cfg().seagulls.stealCooldownTicks();
		TARGETED.remove(player.getUUID());
		this.stage = Stage.ESCAPE;
		this.until = this.now() + 600;
		this.laughAt = this.now() + this.randomBetween(8, 16); // off it goes, laughing
		// Off with it, away from the player and toward the gull's own shore.
		Vec3 away = this.bird.position().subtract(player.position());
		away = new Vec3(away.x, 0, away.z);
		if (away.lengthSqr() < 1.0E-3) {
			away = new Vec3(1, 0, 0);
		}
		Vec3 toHome = this.gull.homeCentre().subtract(this.bird.position());
		Vec3 dir = away.normalize().add(new Vec3(toHome.x, 0, toHome.z).normalize().scale(0.5)).normalize();
		Vec3 out = this.bird.position().add(dir.scale(this.randomBetween(10, 18))).add(0, 3, 0);
		this.flight().flyTo(this, out, Urgency.URGENT);
	}

	private void tickEscape() {
		if (this.laughAt > 0 && this.now() >= this.laughAt) {
			this.laughAt = 0;
			this.gull.laugh();
		}
		BirdFlightControl flight = this.flight();
		IntentStatus status = flight.status(this);
		if (!this.landingIssued && status != IntentStatus.ACTIVE) {
			this.landingIssued = true;
			Vec3 near = this.bird.position();
			Vec3 spot = Spots.openWater(this.level(), near, 10, this.bird.getRandom(), 10);
			if (spot == null) {
				PerchFinder.Perch perch = PerchFinder.find(this.bird, near, 12, 12, PerchFinder.Kind.GROUND, near, false, this.data().perches);
				spot = perch != null ? perch.point() : null;
			}
			if (spot != null) {
				flight.landAt(this, spot, Urgency.NORMAL);
			} else {
				flight.clearIntent(this);
			}
			return;
		}
		if (this.landingIssued && flight.landed() && status != IntentStatus.ACTIVE) {
			this.stage = Stage.EAT;
			this.stageUntil = this.now() + this.randomBetween(30, 60);
		}
	}

	private void tickEat() {
		if (this.now() >= this.stageUntil && this.flight().landed()) {
			this.gull.eatHeldItem();
			this.until = this.now();
		}
	}

	@Override
	public void stop() {
		super.stop();
		if (this.target != null) {
			TARGETED.remove(this.target.getUUID());
		}
		this.target = null;
		this.noticed = null;
	}
}
