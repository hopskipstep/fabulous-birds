package com.example.fabulousbirds.flight;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBirdsConfig.Flight;
import com.example.fabulousbirds.debug.TrajectoryProbe;
import com.example.fabulousbirds.net.BirdPathDebugPayload;
import com.example.fabulousbirds.world.BirdShapes;
import com.example.fabulousbirds.world.PerchFinder;
import com.example.fabulousbirds.world.Spots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The parrot's flight brain stem: an autopilot plus the physics adapter.
 *
 * <p>Goals do not push the bird around directly. They hand it an <em>intent</em>:
 * <ul>
 *   <li>{@link #flyTo}: fly toward a point and pass through it.</li>
 *   <li>{@link #landAt}: approach, flare and settle onto a spot.</li>
 *   <li>{@link #landOnEntity}: land on a shoulder.</li>
 *   <li>{@link #orbit}: circle a point, optionally on a thermal.</li>
 *   <li>{@link #steer}: follow a desired velocity, used for flocking.</li>
 *   <li>{@link #walkTo}: walk on the ground.</li>
 * </ul>
 * The intent comes with an urgency.
 *
 * <p>{@link #tick()} runs in the mob's AI step and turns the intent into a command: bank, path angle,
 * thrust and drag. {@link #travel} replaces {@code LivingEntity.travel} while the bird is airborne and
 * integrates that command with {@link FlightPhysics}.
 *
 * <p>Vanilla navigation still works: {@code BirdNavigation} feeds its path to {@link #followNavigation}. A
 * foreign {@link #setWantedPosition} call becomes a short-lived fly-to intent.
 */
public class BirdFlightControl extends MoveControl<Mob> {
	public enum IntentKind { NONE, FLY_TO, LAND_AT, LAND_ON_ENTITY, ORBIT, STEER, WALK_TO, HOLD, PLUNGE }

	public enum IntentStatus { IDLE, ACTIVE, DONE, FAILED }

	public enum LandPhase { APPROACH, FINAL, FLARE, SETTLE }

	/** A plunge-dive for a fish: line up above it, dive, under water, back up. */
	public enum PlungeStage { LINE_UP, DIVE, UNDER, SURFACING }

	/** Intent owners that are not goals. */
	public static final Object NAV = new Object();
	public static final Object FOREIGN = new Object();
	public static final Object AUTO = new Object();

	private static final double DEG = Math.PI / 180.0;
	private static final double APPROACH_SPEED = 0.17;
	private static final int MAX_GO_AROUNDS = 3;

	public final FlightState state = new FlightState();
	public final ObstacleSensor sensor = new ObstacleSensor();
	private FlightMode mode = FlightMode.GROUNDED;
	private int modeTicks;
	private int ticks;

	// ---- intent
	private IntentKind kind = IntentKind.NONE;
	private @Nullable Object owner;
	private IntentStatus status = IntentStatus.IDLE;
	private Urgency urgency = Urgency.NORMAL;
	private Vec3 target = Vec3.ZERO;
	private int intentTtl;
	private int intentAge;
	private double walkSpeed = 1.0;
	private double orbitRadius;
	private boolean orbitCcw;
	private boolean orbitThermal;
	private double orbitTopY;
	private boolean orbitClimb;
	private @Nullable Entity carrier;
	private int carrierSide;
	private Vec3 steerVelocity = Vec3.ZERO;

	// ---- landing
	private LandPhase landPhase = LandPhase.APPROACH;
	private @Nullable Vec3 gate;
	private Vec3 laneDir = Vec3.ZERO;
	private boolean dropIn;
	private int goArounds;
	private int phaseStartTick;
	/** After a go-around, fly the climb-out leg before trying final again. */
	private int climbOutUntil;

	// ---- autopilot memory
	private boolean flapPhase = true;
	private int phaseTicks;
	private int flutterUntil;
	private int hoverTicks;
	private int hoverCooldownUntil;
	private int noIntentTicks;
	private int nextAutoSearch;
	private double bestDist = Double.MAX_VALUE;
	/** The one slow-flutter retry of the current stall is used up (cleared when the bird gets closer again). */
	private boolean flutterRetried;
	private int lastProgressTick;
	private int groundAirTicks;
	private int groundAirGrace;
	private int stumbleTicks;
	private boolean nearPlayer = true;
	private @Nullable Vec3 debugAim;

	// ---- take-off toward open space (flight.open_takeoff): the launch direction held until the way to the aim is clear
	private @Nullable Vec3 launchDir;
	private double launchGamma;
	private int launchUntil;
	/** Times this landing came down on the ground away from its spot and set off again. */
	private int relaunches;

	// ---- water (swimming birds: gulls)
	/** How far below the water surface a floating bird's feet are, blocks. */
	private static final double FLOAT_DEPTH = 0.25;
	private Vec3 waterVel = Vec3.ZERO;
	/** Take-off from the water: a running start, low and flat, until this tick. */
	private int waterRunUntil;
	private PlungeStage plungeStage = PlungeStage.LINE_UP;
	private int plungeTries;
	private int plungeUnderTicks;
	private @Nullable Vec3 plungeGate;
	private boolean plungeRunIn;
	/** A plunge dive starts this far (horizontally) from the fish, from about 12 blocks up: a steep line down. */
	private static final double DIVE_ENTRY = 3.0;
	/** Swimmers (gulls) on the ground walk to a landing spot this close on about the same level, instead of hopping. */
	private static final double WALK_RANGE = 6.0;
	/** The current LAND_AT stopped trying to walk there (stuck): hop or fly instead. */
	private boolean walkGaveUp;
	/** Ticks in a row a walk has been stopped by something it can't step or jump up (a wall, a cliff). */
	private int walkBlockedTicks;
	/** A jump up a step is under way until this tick, toward {@link #stepJumpDir} (kept pushing forward in the air). */
	private int stepJumpUntil;
	private Vec3 stepJumpDir = Vec3.ZERO;

	// ---- physics adapter memory
	private double lastSetX, lastSetY, lastSetZ;
	private @Nullable Vec3 lastPos;
	private boolean dirty = true;

	public @Nullable TrajectoryProbe probe;

	public BirdFlightControl(final Mob mob) {
		super(mob);
	}

	// =====================================================================================================
	// Intent API
	// =====================================================================================================

	public void flyTo(final Object owner, final Vec3 target, final Urgency urgency) {
		this.setIntent(owner, IntentKind.FLY_TO, target, urgency, 0);
	}

	public void landAt(final Object owner, final Vec3 spot, final Urgency urgency) {
		this.setIntent(owner, IntentKind.LAND_AT, spot, urgency, 0);
	}

	public void landOnEntity(final Object owner, final Entity carrier, final int side, final Urgency urgency) {
		boolean same = this.kind == IntentKind.LAND_ON_ENTITY && this.owner == owner && this.carrier == carrier;
		this.setIntent(owner, IntentKind.LAND_ON_ENTITY, carrier.position(), urgency, 0);
		if (!same) {
			this.carrier = carrier;
			this.carrierSide = side;
		}
	}

	public void orbit(final Object owner, final Vec3 center, final double radius, final boolean ccw, final boolean thermal, final double topY) {
		this.setIntent(owner, IntentKind.ORBIT, center, thermal ? Urgency.CALM : Urgency.NORMAL, 0);
		this.orbitRadius = radius;
		this.orbitCcw = ccw;
		this.orbitThermal = thermal;
		this.orbitTopY = topY;
		this.orbitClimb = false;
	}

	/**
	 * Climb in wide powered circles around {@code center} until {@code topY}, then the intent is DONE. The climb is
	 * kept just under the steep-climb limit, so the bird circles widely instead of corkscrewing.
	 */
	public void climbOrbit(final Object owner, final Vec3 center, final double radius, final boolean ccw, final double topY) {
		this.orbit(owner, center, radius, ccw, false, topY);
		this.orbitClimb = true;
	}

	/** Boids-style steering: must be re-issued every tick or two (expires after 4 ticks). */
	public void steer(final Object owner, final Vec3 desiredVelocity, final Urgency urgency) {
		this.setIntent(owner, IntentKind.STEER, this.target, urgency, 4);
		this.steerVelocity = desiredVelocity;
	}

	/**
	 * Plunge-dive for something under water at {@code target} (a fish): line up above it, dive in steeply, swim after it
	 * for a moment under water, then come back up and float. DONE once back at the surface (whether or not the goal
	 * caught anything), FAILED if the dive can't be lined up. Swimming birds only.
	 */
	public void plunge(final Object owner, final Vec3 target) {
		boolean same = this.owner == owner && this.kind == IntentKind.PLUNGE && this.status == IntentStatus.ACTIVE;
		if (same) {
			this.target = target; // the fish moved: follow it, keep the stage
			return;
		}
		this.setIntent(owner, IntentKind.PLUNGE, target, Urgency.URGENT, 0);
		this.plungeStage = PlungeStage.LINE_UP;
		this.plungeGate = null;
		this.plungeTries = 0;
		this.plungeUnderTicks = 0;
	}

	/** Under water: stop chasing and come back up (the goal caught its fish, or gave up). */
	public void surface() {
		if (this.kind == IntentKind.PLUNGE && this.plungeStage == PlungeStage.UNDER) {
			this.plungeStage = PlungeStage.SURFACING;
		}
	}

	public PlungeStage plungeStage() {
		return this.plungeStage;
	}

	public void walkTo(final Object owner, final Vec3 target, final double speedModifier) {
		this.setIntent(owner, IntentKind.WALK_TO, target, Urgency.CALM, 0);
		this.walkSpeed = speedModifier;
	}

	/** Stay airborne, circling loosely, without auto-landing. */
	public void hold(final Object owner) {
		this.setIntent(owner, IntentKind.HOLD, this.mob.position(), Urgency.CALM, 0);
	}

	/** A ground hop is coming: don't treat the next {@code ticks} ticks in the air as a fall. */
	public void allowGroundHop(final int ticks) {
		this.groundAirGrace = ticks;
	}

	/** Jump into the air now (goals call this, then give a flight intent). */
	public void takeOff(final Vec3 toward, final Urgency urgency) {
		if (this.mode == FlightMode.GROUNDED || this.mode == FlightMode.SWIM) {
			this.startTakeoff(toward, urgency);
		}
	}

	public void clearIntent(final Object owner) {
		if (this.owner == owner) {
			this.clearInternal();
		}
	}

	/** Status of {@code owner}'s intent; {@code IDLE} if someone else's intent replaced it. */
	public IntentStatus status(final Object owner) {
		return this.owner == owner ? this.status : IntentStatus.IDLE;
	}

	public boolean ownedBy(final Object owner) {
		return this.owner == owner && this.status == IntentStatus.ACTIVE;
	}

	/** Path following from {@code BirdNavigation}: the look-ahead point on the path, refreshed every tick. */
	public void followNavigation(final Vec3 aim, final double speedModifier) {
		if (this.status == IntentStatus.ACTIVE && this.owner != NAV && this.owner != AUTO && this.owner != FOREIGN) {
			// A goal of ours drives the bird; stale vanilla navigation must not override it.
			return;
		}
		this.setIntent(NAV, IntentKind.FLY_TO, aim, urgencyFor(speedModifier), 3);
	}

	@Override
	public void setWantedPosition(final double x, final double y, final double z, final double speedModifier) {
		this.speedModifier = speedModifier;
		if (this.status == IntentStatus.ACTIVE && this.owner != NAV && this.owner != AUTO && this.owner != FOREIGN) {
			return;
		}
		this.setIntent(FOREIGN, IntentKind.FLY_TO, new Vec3(x, y, z), urgencyFor(speedModifier), 3);
	}

	@Override
	public boolean hasWanted() {
		return this.status == IntentStatus.ACTIVE && this.kind != IntentKind.NONE && this.kind != IntentKind.HOLD;
	}

	private static Urgency urgencyFor(final double speedModifier) {
		if (speedModifier < 0.9) return Urgency.CALM;
		if (speedModifier < 1.2) return Urgency.NORMAL;
		if (speedModifier < 1.6) return Urgency.URGENT;
		return Urgency.PANIC;
	}

	private void setIntent(final Object owner, final IntentKind kind, final Vec3 target, final Urgency urgency, final int ttl) {
		boolean same = this.owner == owner && this.kind == kind && this.status == IntentStatus.ACTIVE
			&& (kind == IntentKind.STEER || kind == IntentKind.LAND_ON_ENTITY || this.target.distanceToSqr(target) < 0.0625);
		this.urgency = urgency;
		this.intentTtl = ttl;
		if (same) {
			if (kind == IntentKind.FLY_TO || kind == IntentKind.STEER) {
				this.target = target; // small moves (look-ahead point) keep the intent's state
			}
			return;
		}
		boolean refresh = this.owner == owner && this.kind == kind && this.status == IntentStatus.ACTIVE && kind == IntentKind.FLY_TO;
		this.owner = owner;
		this.kind = kind;
		this.target = target;
		this.status = IntentStatus.ACTIVE;
		this.carrier = kind == IntentKind.LAND_ON_ENTITY ? this.carrier : null;
		if (!refresh) {
			this.intentAge = 0;
			this.relaunches = 0;
			this.walkGaveUp = false;
			this.walkBlockedTicks = 0;
			this.bestDist = Double.MAX_VALUE;
			this.lastProgressTick = this.ticks;
			this.flutterRetried = false;
		}
		this.noIntentTicks = 0;
		if (kind == IntentKind.LAND_AT) {
			this.goArounds = 0;
			this.planLanding();
		}
	}

	private void clearInternal() {
		this.kind = IntentKind.NONE;
		this.owner = null;
		this.status = IntentStatus.IDLE;
		this.carrier = null;
		this.intentTtl = 0;
	}

	private void finish(final IntentStatus result) {
		this.status = result;
		if (result == IntentStatus.FAILED && (this.kind == IntentKind.LAND_AT || this.kind == IntentKind.WALK_TO)
			&& FabulousBirdsConfig.get().flight.skipUnreachable && this.mob instanceof com.example.fabulousbirds.FabulousBird fb) {
			// Don't pick this spot again for a minute.
			fb.fabulousbirds$brain().markUnreachable(this.spotBlock(this.target), this.mob.level().getGameTime() + PerchFinder.UNREACHABLE_TICKS);
		}
		if (this.owner == NAV || this.owner == FOREIGN || this.owner == AUTO) {
			this.clearInternal();
		}
	}

	/** The block whose top {@code spot} is on (or the one below, if {@code spot} is in an empty block). */
	private BlockPos spotBlock(final Vec3 spot) {
		BlockPos b = BlockPos.containing(spot.x, spot.y - 0.01, spot.z);
		var level = this.mob.level();
		return level.getBlockState(b).getCollisionShape(level, b).isEmpty() ? b.below() : b;
	}

	// =====================================================================================================
	// Queries
	// =====================================================================================================

	public FlightMode mode() {
		return this.mode;
	}

	public int modeTicks() {
		return this.modeTicks;
	}

	public boolean airborne() {
		return this.mode.airborne();
	}

	public boolean landed() {
		return this.mode == FlightMode.GROUNDED && this.mob.onGround() || this.afloat();
	}

	/** Floating at the water surface (swimming birds). */
	public boolean afloat() {
		if (this.mode != FlightMode.SWIM || !this.swimmer() || !this.mob.isInWater()) {
			return false;
		}
		double surface = Spots.surfaceAbove(this.mob.level(), this.mob.position().add(0, 0.3, 0));
		return !Double.isNaN(surface) && Math.abs(this.mob.getY() - (surface - FLOAT_DEPTH)) < 0.3;
	}

	private boolean swimmer() {
		return com.example.fabulousbirds.Birds.profile(this.mob).swims();
	}

	public IntentKind intentKind() {
		return this.kind;
	}

	public Vec3 intentTarget() {
		return this.target;
	}

	public @Nullable Object intentOwner() {
		return this.owner;
	}

	public double stamina() {
		return this.state.stamina;
	}

	public boolean tired() {
		return this.state.stamina < 0.2;
	}

	public boolean flapPhase() {
		return this.flapPhase;
	}

	/** Turn radius at the current speed and the normal bank limit. */
	public double turnRadius() {
		Flight p = FabulousBirdsConfig.get().flight;
		return FlightPhysics.turnRadius(p, Math.max(this.state.speed, 0.15), p.maxBankDeg * DEG);
	}

	/** Set when the visible flight state (mode, flapping) changed; cleared by the sync code. */
	public boolean consumeDirty() {
		boolean d = this.dirty;
		this.dirty = false;
		return d;
	}

	public @Nullable Vec3 debugAim() {
		return this.debugAim;
	}

	public String describe() {
		return String.format("mode=%s(%d) V=%.3f hdg=%.0f gamma=%.1f bank=%.1f stamina=%.2f intent=%s/%s target=%s land=%s goArounds=%d",
			this.mode, this.modeTicks, this.state.speed, Math.toDegrees(this.state.heading), Math.toDegrees(this.state.gamma),
			Math.toDegrees(this.state.bank), this.state.stamina, this.kind, this.status,
			String.format("%.1f %.1f %.1f", this.target.x, this.target.y, this.target.z), this.landPhase, this.goArounds);
	}

	/** The autopilot's state for the path overlay ({@code /fabulousbirds debug paths}). */
	public BirdPathDebugPayload.Entry debugEntry(final String goals, final int leader, final @Nullable BlockPos perch,
		final java.util.List<BlockPos> unreachable) {
		boolean active = this.status == IntentStatus.ACTIVE;
		boolean landing = active && (this.kind == IntentKind.LAND_AT || this.kind == IntentKind.WALK_TO) && this.mode.airborne();
		float circle = 0;
		if (active && this.kind == IntentKind.ORBIT) {
			circle = (float) this.orbitRadius;
		} else if (active && this.kind == IntentKind.HOLD) {
			circle = (float) Math.max(4.0, this.turnRadius() * 1.5);
		}
		String ownerName = this.owner == null ? "-" : this.owner == NAV ? "NAV" : this.owner == AUTO ? "AUTO" : this.owner == FOREIGN ? "FOREIGN"
			: this.owner.getClass() == Object.class || this.owner.getClass().getSimpleName().isEmpty() ? "other" : this.owner.getClass().getSimpleName();
		return new BirdPathDebugPayload.Entry(this.mob.getId(), (byte) this.mode.ordinal(), (byte) this.kind.ordinal(), (byte) this.status.ordinal(),
			(byte) this.urgency.ordinal(), (byte) (landing ? this.landPhase.ordinal() : -1), this.target, landing ? this.gate : null, this.debugAim,
			active && this.kind == IntentKind.STEER ? this.steerVelocity : Vec3.ZERO, circle,
			circle > 0 && this.kind == IntentKind.ORBIT && (this.orbitClimb || this.orbitThermal) ? (float) this.orbitTopY : Float.NaN, (float) this.state.speed,
			(float) this.state.stamina, (byte) this.goArounds, ownerName, goals, leader, perch, unreachable);
	}

	/** Gametests force a mode or speed through this. */
	public void forceState(final FlightMode mode, final double speed, final double headingRad, final double gammaRad) {
		this.state.speed = speed;
		this.state.heading = headingRad;
		this.state.gamma = gammaRad;
		this.state.bank = 0;
		this.state.updateVelocity();
		this.mob.setDeltaMovement(this.state.vx, this.state.vy, this.state.vz);
		this.lastSetX = this.state.vx;
		this.lastSetY = this.state.vy;
		this.lastSetZ = this.state.vz;
		this.lastPos = this.mob.position();
		this.setMode(mode);
	}

	// =====================================================================================================
	// Tick: intent -> command
	// =====================================================================================================

	private void setMode(final FlightMode next) {
		if (next != this.mode) {
			if (next.flapping() != this.mode.flapping() || next != this.mode) {
				this.dirty = true;
			}
			this.mode = next;
			this.modeTicks = 0;
			if ((next.airborne() || next == FlightMode.PLUNGE) && com.example.fabulousbirds.Birds.resting(this.mob)) {
				// Whatever made it take off, a bird in the air is no longer resting (the pose would stay on otherwise).
				com.example.fabulousbirds.Birds.setResting(this.mob, false);
			}
			if (next == FlightMode.HOVER) {
				this.hoverTicks = 0;
			}
		}
	}

	@Override
	public void tick() {
		Mob bird = this.mob;
		Flight p = FabulousBirdsConfig.get().flight;
		this.ticks++;
		this.modeTicks++;
		this.intentAge++;
		if (this.intentTtl > 0 && --this.intentTtl == 0 && this.status == IntentStatus.ACTIVE) {
			this.clearInternal();
		}
		if (this.ticks % 20 == 0) {
			this.nearPlayer = bird.level().hasNearbyAlivePlayer(bird.getX(), bird.getY(), bird.getZ(),
				FabulousBirdsConfig.get().performance.lodPlayerDistance);
		}
		this.debugAim = null;
		bird.setZza(0);
		bird.setXxa(0);
		bird.setYya(0);

		if (bird.isPassenger() || bird.isNoAi()) {
			this.setMode(FlightMode.PASSIVE);
			this.operation = Operation.WAIT;
			return;
		}
		if (this.mode == FlightMode.PASSIVE) {
			this.resync();
		}
		boolean hoppingOut = this.mode == FlightMode.SETTLE && this.modeTicks < 8 && this.swimmer(); // onto the shore
		if (bird.isInLiquid() && this.mode != FlightMode.TAKEOFF && !hoppingOut) {
			if (this.swimmer() && bird.isInWater() && !bird.isInLava()) {
				this.tickWater();
			} else {
				this.tickSwim();
			}
			return;
		}
		if (this.mode == FlightMode.PLUNGE) {
			this.setMode(FlightMode.SWIM); // left the water while under it (shallows, a current): start over from the air
		}
		if (this.mode == FlightMode.SWIM) {
			this.resync();
		}

		if (this.mode == FlightMode.GROUNDED) {
			this.tickGround(p);
		} else {
			this.tickAir(p);
		}
		this.operation = this.hasWanted() ? Operation.MOVE_TO : Operation.WAIT;

		if (FabulousBirdsConfig.get().debug.particles && this.ticks % 4 == 0 && bird.level() instanceof ServerLevel level) {
			if (this.status == IntentStatus.ACTIVE) {
				level.sendParticles(ParticleTypes.END_ROD, this.target.x, this.target.y + 0.1, this.target.z, 1, 0, 0, 0, 0);
			}
			if (this.debugAim != null) {
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, this.debugAim.x, this.debugAim.y, this.debugAim.z, 1, 0, 0, 0, 0);
			}
		}
	}

	private void tickSwim() {
		this.setMode(FlightMode.SWIM);
		Flight p = FabulousBirdsConfig.get().flight;
		this.state.stamina = Math.min(1.0, this.state.stamina + p.staminaRegenRest * 0.25);
		// Parrots hate water: once afloat for a moment, burst out of it.
		if (this.modeTicks > 15 && this.state.stamina > 0.1 && this.mob.isInWater()) {
			Vec3 toward = this.status == IntentStatus.ACTIVE ? this.target : this.mob.position().add(this.mob.getLookAngle().scale(4));
			this.startTakeoff(toward, Urgency.URGENT);
		}
	}

	// ---------------------------------------------------------------------------------------------- water (gulls)

	/**
	 * A swimming bird in the water: floats at the surface, paddles to spots on the water, climbs out onto the shore, and
	 * takes off with a run over the water for anything further. Under water after a plunge it swims, then comes up.
	 */
	private void tickWater() {
		Mob bird = this.mob;
		Flight p = FabulousBirdsConfig.get().flight;
		if (this.mode.airborne()) {
			this.enterWater();
		}
		if (this.mode == FlightMode.PLUNGE) {
			this.tickUnderWater();
			return;
		}
		this.setMode(FlightMode.SWIM);
		this.state.stamina = Math.min(1.0, this.state.stamina + p.staminaRegenRest * 0.5);
		Vec3 pos = bird.position();
		Vec3 paddle = Vec3.ZERO;
		if (this.status == IntentStatus.ACTIVE) {
			double dx = this.target.x - pos.x;
			double dz = this.target.z - pos.z;
			double dh = Math.sqrt(dx * dx + dz * dz);
			boolean targetOnWater = this.onWater(this.target);
			switch (this.kind) {
				case LAND_AT, WALK_TO -> {
					if (targetOnWater && dh < 0.7) {
						this.finish(IntentStatus.DONE);
					} else if (targetOnWater && dh < 12) {
						paddle = new Vec3(dx / dh, 0, dz / dh).scale(Math.min(0.045, dh * 0.05));
						if (this.intentAge > 400) {
							this.finish(IntentStatus.FAILED);
						}
					} else if (!targetOnWater && dh < 1.6 && this.target.y - pos.y < 1.4) {
						this.hop(this.target); // up onto the shore
					} else {
						this.waterTakeoff(this.target);
					}
				}
				case PLUNGE -> {
					if (this.plungeStage == PlungeStage.SURFACING || this.plungeStage == PlungeStage.UNDER) {
						this.finish(IntentStatus.DONE); // back up at the surface
					} else {
						this.waterTakeoff(this.target.add(0, 8, 0));
					}
				}
				case FLY_TO, ORBIT, STEER, HOLD -> this.waterTakeoff(this.kind == IntentKind.STEER ? pos.add(this.steerVelocity.scale(10)) : this.target);
				case LAND_ON_ENTITY -> this.waterTakeoff(this.carrier != null ? this.carrier.position() : this.target);
				case NONE -> {
				}
			}
		}
		if (this.mode != FlightMode.SWIM) {
			return; // took off or hopped out
		}
		double surface = Spots.surfaceAbove(bird.level(), pos.add(0, 0.3, 0));
		double floatY = Double.isNaN(surface) ? pos.y : surface - FLOAT_DEPTH;
		double bob = Math.sin((this.ticks + bird.getId() * 7) * 0.12) * 0.004;
		Vec3 dm = bird.getDeltaMovement(); // keeps what currents and pushes added since last tick
		double vx = dm.x * 0.8 + paddle.x * 0.2;
		double vz = dm.z * 0.8 + paddle.z * 0.2;
		double vy = FlightPhysics.clamp((floatY - pos.y) * 0.3, -0.1, 0.08) + bob;
		this.waterVel = new Vec3(vx, vy, vz);
		if (paddle.lengthSqr() > 1.0E-6) {
			this.turnToward(Math.atan2(-paddle.x, paddle.z), 12);
		}
		this.state.speed = 0;
		this.state.bank = 0;
	}

	/** Whether {@code point} is on open water (its column's top is water). */
	private boolean onWater(final Vec3 point) {
		Vec3 surface = Spots.waterSurface(this.mob.level(), point.x, point.z);
		return surface != null && Math.abs(surface.y - point.y) < 1.5;
	}

	private void turnToward(final double headingRad, final float maxDeg) {
		float want = (float) (headingRad / DEG);
		float yaw = this.mob.getYRot();
		float turned = yaw + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(want - yaw), -maxDeg, maxDeg);
		this.mob.setYRot(turned);
		this.mob.yBodyRot = turned;
		this.mob.setYHeadRot(turned);
	}

	/** Coming down into the water: a splash; a plunge goes on under water with most of its speed. */
	private void enterWater() {
		Mob bird = this.mob;
		FlightState s = this.state;
		double speed = Math.sqrt(s.vx * s.vx + s.vy * s.vy + s.vz * s.vz);
		if (bird.level() instanceof ServerLevel level) {
			int n = speed > 0.3 ? 14 : 5;
			level.sendParticles(ParticleTypes.SPLASH, bird.getX(), bird.getY() + 0.2, bird.getZ(), n, 0.2, 0.05, 0.2, 0.2);
			if (speed > 0.25) {
				level.sendParticles(ParticleTypes.BUBBLE, bird.getX(), bird.getY(), bird.getZ(), 8, 0.15, 0.2, 0.15, 0.05);
			}
			bird.playSound(speed > 0.3 ? net.minecraft.sounds.SoundEvents.PLAYER_SPLASH_HIGH_SPEED : net.minecraft.sounds.SoundEvents.GENERIC_SPLASH,
				speed > 0.3 ? 0.35F : 0.2F, 1.2F + bird.getRandom().nextFloat() * 0.3F);
		}
		boolean diving = this.status == IntentStatus.ACTIVE && this.kind == IntentKind.PLUNGE && this.plungeStage == PlungeStage.DIVE;
		if (diving) {
			this.plungeStage = PlungeStage.UNDER;
			this.plungeUnderTicks = 0;
			this.waterVel = new Vec3(s.vx, s.vy, s.vz).scale(0.75);
			this.setMode(FlightMode.PLUNGE);
		} else {
			this.waterVel = new Vec3(s.vx * 0.3, Math.max(s.vy, -0.1) * 0.3, s.vz * 0.3);
			this.setMode(FlightMode.SWIM);
		}
		this.state.speed = 0;
		this.state.bank = 0;
		this.launchDir = null;
		bird.setXRot(0);
	}

	/** Under water after a plunge: momentum, then a few seconds of swimming after the target, then back up. */
	private void tickUnderWater() {
		Mob bird = this.mob;
		Vec3 pos = bird.position();
		Vec3 v = this.waterVel;
		this.plungeUnderTicks++;
		boolean chasing = this.status == IntentStatus.ACTIVE && this.kind == IntentKind.PLUNGE && this.plungeStage == PlungeStage.UNDER
			&& this.plungeUnderTicks < 40;
		if (chasing) {
			Vec3 to = this.target.subtract(pos.add(0, 0.25, 0));
			double d = to.length();
			Vec3 accel = d > 1.0E-3 ? to.scale(0.035 / d) : Vec3.ZERO;
			v = v.scale(0.86).add(accel);
			double max = 0.28;
			if (v.length() > max) {
				v = v.normalize().scale(max);
			}
		} else {
			if (this.kind == IntentKind.PLUNGE && this.plungeStage == PlungeStage.UNDER) {
				this.plungeStage = PlungeStage.SURFACING;
			}
			v = new Vec3(v.x * 0.85, Math.min(0.22, v.y * 0.85 + 0.03), v.z * 0.85); // buoyant: up it goes
		}
		this.waterVel = v;
		if (v.horizontalDistanceSqr() > 1.0E-4) {
			this.turnToward(Math.atan2(-v.x, v.z), 20);
		}
		double surface = Spots.surfaceAbove(bird.level(), pos.add(0, 0.3, 0));
		boolean up = Double.isNaN(surface) || pos.y >= surface - FLOAT_DEPTH - 0.05;
		if (!chasing && up) {
			this.setMode(FlightMode.SWIM);
			if (bird.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.SPLASH, bird.getX(), bird.getY() + 0.3, bird.getZ(), 6, 0.15, 0.05, 0.15, 0.1);
			}
			if (this.status == IntentStatus.ACTIVE && this.kind == IntentKind.PLUNGE) {
				this.finish(IntentStatus.DONE);
			}
		}
		if (this.plungeUnderTicks > 160) {
			this.setMode(FlightMode.SWIM); // stuck under something: just float up from here
		}
	}

	/** Lift off the water: a short run over the surface with fast wingbeats, then up. */
	private void waterTakeoff(final Vec3 toward) {
		this.startTakeoff(toward, this.urgency.hurried() ? this.urgency : Urgency.NORMAL);
		this.state.speed = 0.17;
		this.state.gamma = 4 * DEG;
		this.state.updateVelocity();
		this.applyLaunch();
		this.waterRunUntil = this.ticks + 10;
	}

	/** Moves a bird in the water (floating or diving) by its own velocity: no vanilla swimming. */
	private boolean travelWater() {
		Mob bird = this.mob;
		Vec3 v = this.waterVel;
		bird.move(MoverType.SELF, v);
		if (bird.horizontalCollision) {
			v = new Vec3(0, v.y, 0);
		}
		bird.setDeltaMovement(v);
		this.waterVel = v;
		this.lastSetX = v.x;
		this.lastSetY = v.y;
		this.lastSetZ = v.z;
		this.lastPos = bird.position();
		bird.resetFallDistance();
		if (this.mode == FlightMode.PLUNGE) {
			double h = v.horizontalDistance();
			bird.setXRot((float) FlightPhysics.clamp(-Math.toDegrees(Math.atan2(v.y, Math.max(h, 0.01))) * 0.6, -45, 45));
		} else {
			bird.setXRot(0);
		}
		if (this.probe != null) {
			this.probe.sample(this, bird);
		}
		return true;
	}

	/**
	 * A plunge from the air: line up 8–12 blocks above the target, then dive at it steeply with wings tucked. If the dive
	 * overshoots, climb out and try again (three tries).
	 */
	private void tickPlungeAir(final Flight p) {
		Mob bird = this.mob;
		FlightState s = this.state;
		Vec3 pos = bird.position();
		Vec3 water = Spots.waterSurface(bird.level(), this.target.x, this.target.z);
		if (water == null || this.intentAge > 600) {
			this.finish(IntentStatus.FAILED);
			this.tickAutoLand(p);
			return;
		}
		double dx = this.target.x - pos.x;
		double dz = this.target.z - pos.z;
		double dh = Math.sqrt(dx * dx + dz * dz);
		double above = pos.y - water.y;
		if (this.plungeStage != PlungeStage.DIVE) {
			this.plungeStage = PlungeStage.LINE_UP;
			// A run-in like a landing lane: out to a gate ~11 blocks from the fish, 12 up, then straight at it (a long
			// straight to line up on); the dive starts about 3–4.5 blocks out, nearly over the fish, and goes down
			// steeply (see the pitch-over below).
			double entry = DIVE_ENTRY;
			double height = water.y + 12;
			if (this.plungeGate == null) {
				Vec3 from = dh > 0.1 ? new Vec3(-dx / dh, 0, -dz / dh) : ObstacleSensor.dir(s.heading + Math.PI, 0);
				this.plungeGate = new Vec3(this.target.x + from.x * (entry + 8), height, this.target.z + from.z * (entry + 8));
				this.plungeRunIn = false;
			}
			double bearingErr = Math.abs(FlightPhysics.wrap(Math.atan2(-dx, dz) - s.heading));
			if (!this.plungeRunIn) {
				Vec3 g = this.plungeGate;
				if (Math.hypot(g.x - pos.x, g.z - pos.z) < Math.max(3.0, this.turnRadius())) {
					this.plungeRunIn = true;
				}
				this.fly(g, cruise(p, Urgency.NORMAL), Urgency.NORMAL, true);
				return;
			}
			if (above > 5.0 && dh < entry + 1.5 && dh > 1.0 && bearingErr < 30 * DEG) {
				this.plungeStage = PlungeStage.DIVE;
				this.phaseStartTick = this.ticks;
				// Wings folded, it stops flying forward and tips over: most of the cruise speed is gone at once.
				s.speed = Math.min(s.speed, 0.15);
			} else {
				if (dh < 1.0 || bearingErr > 60 * DEG && dh < entry + 4) {
					this.plungeGate = null; // passed it or came in crooked: round again
				}
				this.fly(new Vec3(this.target.x, height, this.target.z), cruise(p, Urgency.NORMAL), Urgency.NORMAL, true);
				return;
			}
		}
		// The dive: wings tucked, nose at the water just ahead of the fish.
		this.setMode(FlightMode.DIVE);
		this.debugAim = new Vec3(this.target.x, water.y, this.target.z);
		double gammaDes = FlightPhysics.clamp(Math.atan2(water.y - 0.5 - pos.y, Math.max(dh, 0.3)), -80 * DEG, -55 * DEG);
		s.thrust = 0;
		s.dragMul = 0.45;
		s.gammaCmd = gammaDes;
		// The pitch-over is a quick tip of the folded bird, not a pulled flight curve: up to 15° a tick (the flight
		// physics allows 6), so the line down to the water stays straight and steep.
		s.gamma = s.gamma + FlightPhysics.clamp(gammaDes - s.gamma, -15 * DEG, 15 * DEG);
		s.bankCmd = FlightPhysics.clamp(this.pursuitBank(p, this.debugAim, Urgency.URGENT), -30 * DEG, 30 * DEG);
		this.currentMaxBank = 30 * DEG;
		boolean overshot = dh > 2.5 && (dx * s.vx + dz * s.vz) < 0;
		if (overshot || this.ticks - this.phaseStartTick > 80) {
			if (++this.plungeTries >= 3) {
				this.finish(IntentStatus.FAILED);
			}
			this.plungeStage = PlungeStage.LINE_UP;
			this.plungeGate = null;
			this.setMode(FlightMode.FLAP);
			this.flapPhase = true;
			this.phaseTicks = 0;
			s.gamma = Math.max(s.gamma, 0.15);
		}
	}

	// ---------------------------------------------------------------------------------------------- ground

	private void tickGround(final Flight p) {
		Mob bird = this.mob;
		this.state.stamina = Math.min(1.0, this.state.stamina + p.staminaRegenRest);
		this.state.speed = 0;
		this.state.bank = 0;
		if (!bird.onGround() && this.ticks < this.stepJumpUntil) {
			Vec3 dm = bird.getDeltaMovement();
			bird.setDeltaMovement(this.stepJumpDir.x * 0.1, dm.y, this.stepJumpDir.z * 0.1); // up the step: keep going
		}
		if (!bird.onGround()) {
			// Walked off a ledge, was pushed, or dropped from a shoulder: catch itself after a moment.
			// A short drop (off a step, spawned just above the ground) is not a fall worth flapping for.
			boolean shortDrop = this.groundAirTicks < 12
				&& ObstacleSensor.free(bird, bird.position().add(0, 0.05, 0), new Vec3(0, -1, 0), 1.5) < 1.5;
			if (++this.groundAirTicks > 3 + this.groundAirGrace && !shortDrop) {
				this.catchFall();
			}
			return;
		}
		this.groundAirTicks = 0;
		this.groundAirGrace = 0;
		if (this.status != IntentStatus.ACTIVE) {
			bird.setSpeed(0);
			return;
		}

		Vec3 pos = bird.position();
		double dx = this.target.x - pos.x;
		double dy = this.target.y - pos.y;
		double dz = this.target.z - pos.z;
		double dh = Math.sqrt(dx * dx + dz * dz);
		switch (this.kind) {
			case WALK_TO -> {
				if (dh < 0.35 && Math.abs(dy) < 1.0) {
					this.finish(IntentStatus.DONE);
					bird.setSpeed(0);
				} else if (this.intentAge > 200 || this.walkBlockedTicks > 20) {
					this.finish(IntentStatus.FAILED); // too long, or up against something it can't get over on foot
				} else {
					this.walk(this.target, this.walkSpeed);
				}
			}
			case LAND_AT -> {
				if (dh < 0.6 && Math.abs(dy) < 0.6) {
					this.finish(IntentStatus.DONE);
					bird.setSpeed(0);
				} else if (Math.abs(dy) < 0.6 && dh < 1.2) {
					this.walk(this.target, 0.8);
					if (this.intentAge > 160) {
						this.finish(IntentStatus.FAILED);
					}
				} else if (this.swimmer() && !this.walkGaveUp && dh < WALK_RANGE && dy < 0.55 && dy > -1.2) {
					// Gulls walk across the beach to a spot nearby rather than hop or fly there (but up no more than a
					// step: a fence post or a wall a block up is hopped onto, not walked into).
					this.walk(this.target, 0.8);
					if (this.intentAge > 160 || this.walkBlockedTicks > 20) {
						this.walkGaveUp = true; // stuck (a wall, a hole): hop or fly the rest
					}
				} else if (++this.relaunches > 4 && FabulousBirdsConfig.get().flight.skipUnreachable) {
					// Keeps coming down somewhere else (on the leaves above the spot, say): give up on it.
					this.finish(IntentStatus.FAILED);
				} else if (dh < 3.0 && dy > -2.5 && dy < 2.2) {
					this.hop(this.target);
				} else {
					this.startTakeoff(this.target, this.urgency);
				}
			}
			case FLY_TO -> {
				if (dh < 0.6 && Math.abs(dy) < 1.0) {
					this.finish(IntentStatus.DONE);
				} else if (dh < 1.5 && Math.abs(dy) < 0.6) {
					this.walk(this.target, 1.0);
				} else {
					this.startTakeoff(this.target, this.urgency);
				}
			}
			case STEER -> {
				Vec3 v = this.steerVelocity;
				if (v.y > 0.03 || v.horizontalDistance() > 0.12) {
					this.startTakeoff(pos.add(v.scale(10)), this.urgency);
				}
			}
			case PLUNGE -> this.startTakeoff(this.target.add(0, 8, 0), this.urgency);
			case ORBIT, LAND_ON_ENTITY -> this.startTakeoff(this.kind == IntentKind.LAND_ON_ENTITY && this.carrier != null
				? this.carrier.position() : this.target, this.urgency);
			case HOLD -> this.startTakeoff(pos.add(bird.getLookAngle().scale(4)).add(0, 2, 0), Urgency.CALM);
			case NONE -> bird.setSpeed(0);
		}
	}

	private void walk(final Vec3 to, final double speedModifier) {
		super.setWantedPosition(to.x, to.y, to.z, speedModifier);
		super.tick();
		// Vanilla only jumps for a target right in front: a step on the way to one further off needs a jump of our own.
		Mob bird = this.mob;
		if (bird.horizontalCollision && bird.onGround()) {
			if (this.stepUpAhead(to)) {
				// Hop up onto it: up, and forward the whole way (vanilla gives a jumping mob no way forward while its
				// side touches the step, so it came straight back down).
				Vec3 d = new Vec3(to.x - bird.getX(), 0, to.z - bird.getZ()).normalize();
				this.stepJumpDir = d;
				this.stepJumpUntil = this.ticks + 12;
				bird.setDeltaMovement(d.x * 0.1, 0.46, d.z * 0.1);
				this.allowGroundHop(12); // the jump is not a fall
				this.walkBlockedTicks = 0;
			} else {
				this.walkBlockedTicks++;
			}
		} else if (bird.onGround()) {
			this.walkBlockedTicks = 0;
		}
	}

	/**
	 * Whether the walk toward {@code to} is up against a step the bird can jump: something solid in front at its feet,
	 * no higher than a block, with room for the bird on top of it.
	 */
	private boolean stepUpAhead(final Vec3 to) {
		Mob bird = this.mob;
		Vec3 pos = bird.position();
		Vec3 d = new Vec3(to.x - pos.x, 0, to.z - pos.z);
		if (d.lengthSqr() < 1.0E-4) {
			return false;
		}
		d = d.normalize();
		double reach = bird.getBbWidth() * 0.5 + 0.3;
		double h = bird.getBbHeight();
		boolean feetBlocked = ObstacleSensor.free(bird, pos.add(0, 0.1, 0), d, reach) < reach;
		boolean clearAbove = ObstacleSensor.free(bird, pos.add(0, 1.05, 0), d, reach) >= reach
			&& ObstacleSensor.free(bird, pos.add(0, 1.0 + h, 0), d, reach) >= reach
			&& ObstacleSensor.free(bird, pos.add(0, h, 0), new Vec3(0, 1, 0), 1.1) >= 1.1;
		return feetBlocked && clearAbove;
	}

	/** Short flutter-jump onto a nearby spot (a branch one block up, the next fence post). */
	private void hop(final Vec3 to) {
		Vec3 pos = this.mob.position();
		Vec3 d = to.subtract(pos);
		double dh = d.horizontalDistance();
		this.state.heading = Math.atan2(-d.x, d.z);
		double vy = Math.max(0.18, Math.min(0.42, 0.18 + d.y * 0.11));
		double vh = Math.min(0.12, dh * 0.08);
		this.state.fromVelocity(d.x / Math.max(dh, 0.01) * vh, vy, d.z / Math.max(dh, 0.01) * vh);
		this.applyLaunch();
		this.landPhase = LandPhase.SETTLE;
		this.phaseStartTick = this.ticks;
		this.setMode(FlightMode.SETTLE);
	}

	private void startTakeoff(final Vec3 toward, final Urgency urgency) {
		Mob bird = this.mob;
		Vec3 pos = bird.position();
		double dx = toward.x - pos.x;
		double dz = toward.z - pos.z;
		this.state.heading = dx * dx + dz * dz > 0.01 ? Math.atan2(-dx, dz) : bird.getYRot() * DEG;
		double headroom = ObstacleSensor.free(bird, pos.add(0, bird.getBbHeight() * 0.5, 0), new Vec3(0, 1, 0), 3.0);
		boolean cramped = headroom < 2.0;
		// The leg jump: most of a small bird's launch speed comes from its legs, not its wings.
		this.state.speed = cramped ? 0.2 : 0.26;
		this.state.gamma = cramped ? 0.15 : 55 * DEG;
		this.launchDir = null;
		double dh = Math.sqrt(dx * dx + dz * dz);
		if (dh > 0.1 && this.wallInTheWay(pos, dx, dz, dh)) {
			// Right beside a step or a cliff with the target up behind it: jump straight up its face (fly() keeps it
			// fluttering up until it is over the edge).
			this.state.speed = 0.2;
			this.state.gamma = 85 * DEG;
		} else if (FabulousBirdsConfig.get().flight.openTakeoff) {
			this.chooseLaunch(pos);
		}
		this.state.bank = 0;
		this.state.updateVelocity();
		this.applyLaunch();
		this.flapPhase = true;
		this.urgencyAtTakeoff = urgency;
		this.setMode(FlightMode.TAKEOFF);
		this.sensor.invalidate();
	}

	private Urgency urgencyAtTakeoff = Urgency.NORMAL;

	/** Open air needed along the launch line, blocks. */
	private static final double LAUNCH_CLEAR = 5.0;
	/** Launch directions tried when the way toward the target is blocked: turn from it, climb, and a cost (least first). */
	private static final double[][] LAUNCHES = launches();

	private static double[][] launches() {
		double[] climbs = {55, 20, 5}; // the leg jump, then what flapping flight can hold (about 22°)
		double[] climbCost = {0, 0.15, 0.35};
		java.util.List<double[]> list = new java.util.ArrayList<>();
		for (int turn = -150; turn <= 180; turn += 30) {
			for (int c = 0; c < climbs.length; c++) {
				list.add(new double[] {turn * DEG, climbs[c] * DEG, Math.abs(turn) / 180.0 + climbCost[c]});
			}
		}
		list.sort((a, b) -> Double.compare(a[2], b[2]));
		return list.toArray(new double[0][]);
	}

	/**
	 * Take-off toward open space: if the launch toward the target (heading and climb already in {@link #state}) runs
	 * into something within {@link #LAUNCH_CLEAR} blocks (leaves overhead, a wall beside the bird), launch along the open
	 * direction closest to it instead, and hold that until the way to the aim is clear ({@link #launchAim}).
	 */
	private void chooseLaunch(final Vec3 pos) {
		double heading = this.state.heading;
		if (this.launchFree(pos, ObstacleSensor.dir(heading, this.state.gamma), LAUNCH_CLEAR) >= LAUNCH_CLEAR) {
			return; // the way is open: launch as always
		}
		double[] pick = null;
		double bestFree = 1.5; // boxed in more than this everywhere: launch as always (flutter will sort it out)
		for (double[] l : LAUNCHES) {
			double free = this.launchFree(pos, ObstacleSensor.dir(heading + l[0], l[1]), LAUNCH_CLEAR);
			if (free >= LAUNCH_CLEAR) {
				pick = l;
				break; // the list is sorted by cost: the first open one is the best
			}
			if (free > bestFree) {
				bestFree = free;
				pick = l;
			}
		}
		if (pick == null) {
			return;
		}
		this.state.heading = heading + pick[0];
		this.state.gamma = Math.min(this.state.gamma, pick[1]);
		this.launchGamma = pick[1];
		this.launchDir = ObstacleSensor.dir(this.state.heading, pick[1]);
		this.launchUntil = this.ticks + 24;
	}

	/** Free distance along {@code dir} for the bird's body (rays from its middle and its top). */
	private double launchFree(final Vec3 pos, final Vec3 dir, final double range) {
		double h = this.mob.getBbHeight();
		return Math.min(ObstacleSensor.free(this.mob, pos.add(0, h * 0.5, 0), dir, range),
			ObstacleSensor.free(this.mob, pos.add(0, h * 0.9, 0), dir, range));
	}

	/**
	 * A wall right in front of the bird toward the aim (at its feet or its middle, within a third of a block of its
	 * body), with the aim beyond it and room above the bird to climb.
	 */
	private boolean wallInTheWay(final Vec3 pos, final double dx, final double dz, final double dh) {
		Mob bird = this.mob;
		double reach = bird.getBbWidth() * 0.5 + 0.3;
		if (dh < reach + 0.2) {
			return false;
		}
		Vec3 d = new Vec3(dx / dh, 0, dz / dh);
		double h = bird.getBbHeight();
		boolean blocked = ObstacleSensor.free(bird, pos.add(0, 0.05, 0), d, reach) < reach
			|| ObstacleSensor.free(bird, pos.add(0, h * 0.6, 0), d, reach) < reach;
		return blocked && ObstacleSensor.free(bird, pos.add(0, h, 0), new Vec3(0, 1, 0), 1.5) >= 1.0;
	}

	/**
	 * While a launch toward open space is held: the point to steer for instead of {@code aim}. Released once the
	 * way toward the aim is open (straight at it, or toward it in a 20° climb), on landing, or after 24 ticks.
	 */
	private Vec3 launchAim(final Vec3 aim) {
		Vec3 dir = this.launchDir;
		if (dir == null) {
			return aim;
		}
		Vec3 pos = this.mob.position();
		if (!this.mode.airborne() || this.ticks >= this.launchUntil) {
			this.launchDir = null;
			return aim;
		}
		if ((this.ticks & 1) == 0 && (this.mode != FlightMode.TAKEOFF || this.modeTicks >= 4)) {
			Vec3 to = aim.subtract(pos);
			double dist = to.length();
			double heading = Math.atan2(-to.x, to.z);
			if (dist < 1.0 || this.launchFree(pos, to, Math.min(LAUNCH_CLEAR, dist)) >= Math.min(LAUNCH_CLEAR, dist) - 0.01
				|| this.launchFree(pos, ObstacleSensor.dir(heading, 20 * DEG), LAUNCH_CLEAR) >= LAUNCH_CLEAR) {
				this.launchDir = null;
				return aim;
			}
		}
		return pos.add(dir.scale(8));
	}

	private void applyLaunch() {
		this.mob.setDeltaMovement(this.state.vx, this.state.vy, this.state.vz);
		this.lastSetX = this.state.vx;
		this.lastSetY = this.state.vy;
		this.lastSetZ = this.state.vz;
		this.lastPos = this.mob.position();
		this.mob.setYRot((float) (this.state.heading / DEG));
		this.mob.yBodyRot = this.mob.getYRot();
	}

	/** Airborne without having taken off: flap hard to catch itself. */
	private void catchFall() {
		Vec3 dm = this.mob.getDeltaMovement();
		double h = dm.horizontalDistance();
		this.state.heading = h > 0.01 ? Math.atan2(-dm.x, dm.z) : this.mob.getYRot() * DEG;
		this.state.speed = Math.max(h, 0.12);
		this.state.gamma = Math.max(-0.5, Math.atan2(dm.y, Math.max(h, 0.12)));
		this.state.bank = 0;
		this.state.updateVelocity();
		this.lastSetX = dm.x;
		this.lastSetY = dm.y;
		this.lastSetZ = dm.z;
		this.lastPos = this.mob.position();
		this.flapPhase = true;
		this.urgencyAtTakeoff = Urgency.URGENT;
		this.setMode(FlightMode.TAKEOFF);
		this.groundAirTicks = 0;
	}

	private void resync() {
		Vec3 dm = this.mob.getDeltaMovement();
		this.lastSetX = dm.x;
		this.lastSetY = dm.y;
		this.lastSetZ = dm.z;
		this.lastPos = this.mob.position();
		if (this.mob.onGround() || this.mob.isPassenger() || this.mob.isInLiquid()) {
			this.setMode(FlightMode.GROUNDED);
			return;
		}
		this.state.fromVelocity(dm.x, dm.y, dm.z);
		if (this.state.speed < FabulousBirdsConfig.get().flight.stallSpeed) {
			this.catchFall();
		} else {
			this.setMode(FlightMode.FLAP);
		}
	}

	// ---------------------------------------------------------------------------------------------- air

	private void tickAir(final Flight p) {
		Mob bird = this.mob;
		this.sensor.update(bird, this.state, this.ticks, this.nearPlayer ? 2 : 6);
		this.phaseTicks++;
		FlightState s = this.state;
		s.lift = 0;
		s.dragMul = 1.0;

		if (this.mode == FlightMode.STUMBLE) {
			s.thrust = 0;
			s.dragMul = 1.5;
			s.bankCmd = 0;
			s.gammaCmd = s.gamma;
			if (this.modeTicks >= this.stumbleTicks) {
				this.setMode(FlightMode.FLAP);
			}
			return;
		}
		if (this.mode == FlightMode.HOVER && ++this.hoverTicks > p.maxHoverTicks) {
			this.hoverCooldownUntil = this.ticks + 60;
			this.setMode(FlightMode.FLAP);
			s.speed = Math.max(s.speed, p.stallSpeed + 0.02);
		}

		if (this.status != IntentStatus.ACTIVE || this.kind == IntentKind.NONE) {
			this.tickAutoLand(p);
		} else {
			this.noIntentTicks = 0;
			switch (this.kind) {
				case FLY_TO -> this.tickFlyTo(p);
				case WALK_TO, LAND_AT -> this.tickLanding(p);
				case LAND_ON_ENTITY -> this.tickEntityLanding(p);
				case ORBIT -> this.tickOrbit(p);
				case STEER -> this.tickSteer(p);
				case HOLD -> this.tickHold(p);
				case PLUNGE -> this.tickPlungeAir(p);
				default -> this.tickAutoLand(p);
			}
		}
	}

	private void tickFlyTo(final Flight p) {
		Vec3 pos = this.mob.position();
		double d = pos.distanceTo(this.target);
		if (this.owner != NAV && this.owner != FOREIGN && d < 1.5) {
			this.finish(IntentStatus.DONE);
		}
		if (this.owner != NAV && this.owner != FOREIGN) {
			this.monitorProgress(d, true);
		}
		this.fly(this.target, cruise(p, this.urgency), this.urgency, true);
	}

	private void tickSteer(final Flight p) {
		Vec3 v = this.steerVelocity;
		double speed = FlightPhysics.clamp(v.length(), p.stallSpeed + 0.05, p.cruiseSpeeds[3]);
		Vec3 aim = this.mob.position().add(v.lengthSqr() > 1.0E-6 ? v.normalize().scale(Math.max(4.0, speed * 16)) : this.mob.getLookAngle().scale(4));
		this.fly(aim, speed, this.urgency, true);
	}

	private void tickHold(final Flight p) {
		Vec3 pos = this.mob.position();
		double angle = Math.atan2(pos.z - this.target.z, pos.x - this.target.x) + 0.5;
		double r = Math.max(4.0, this.turnRadius() * 1.5);
		Vec3 aim = new Vec3(this.target.x + Math.cos(angle) * r, this.target.y, this.target.z + Math.sin(angle) * r);
		this.fly(aim, cruise(p, Urgency.CALM), Urgency.CALM, true);
	}

	private void tickOrbit(final Flight p) {
		Vec3 pos = this.mob.position();
		Vec3 c = this.target;
		double dir = this.orbitCcw ? 1 : -1;
		double angle = Math.atan2(pos.z - c.z, pos.x - c.x);
		double aimAngle = angle + dir * 0.55;
		double r = this.orbitRadius;
		double hd = Math.hypot(pos.x - c.x, pos.z - c.z);
		if (this.orbitClimb) {
			if (pos.y >= this.orbitTopY - 1.0) {
				this.finish(IntentStatus.DONE);
			}
			double ax = c.x + Math.cos(aimAngle) * r;
			double az = c.z + Math.sin(aimAngle) * r;
			double reach = Math.hypot(ax - pos.x, az - pos.z);
			Vec3 aim = new Vec3(ax, Math.min(this.orbitTopY, pos.y + reach * 0.35), az); // ~19 degrees
			this.fly(aim, cruise(p, Urgency.NORMAL), Urgency.NORMAL, true);
			return;
		}
		if (!this.orbitThermal) {
			Vec3 aim = new Vec3(c.x + Math.cos(aimAngle) * r, c.y, c.z + Math.sin(aimAngle) * r);
			this.fly(aim, cruise(p, Urgency.CALM), Urgency.CALM, true);
			return;
		}
		if (pos.y >= this.orbitTopY) {
			this.finish(IntentStatus.DONE);
		}
		// Thermal soaring: glide at best-glide speed around the column, the rising air does the climbing.
		Vec3 aim = new Vec3(c.x + Math.cos(aimAngle) * r, pos.y, c.z + Math.sin(aimAngle) * r);
		FlightState s = this.state;
		boolean inside = hd < r + 4;
		if (this.mode == FlightMode.SOAR) {
			if (s.speed < 0.15 || !inside || this.sensor.forward < 3.0) {
				this.setMode(FlightMode.FLAP);
				this.flapPhase = true;
				this.phaseTicks = 0;
			} else {
				this.debugAim = aim;
				s.lift = p.thermalLift;
				s.thrust = 0;
				s.dragMul = 1.0;
				s.gammaCmd = FlightPhysics.glideAngle(p, s.speed) + (s.speed - 0.22) * 2.0;
				s.bankCmd = this.pursuitBank(p, aim, Urgency.CALM);
				this.currentMaxBank = p.maxBankDeg * DEG;
				return;
			}
		}
		this.fly(aim, 0.22, Urgency.CALM, true);
		if ((this.mode == FlightMode.GLIDE || this.mode == FlightMode.FLAP) && s.speed > 0.18 && inside && this.modeTicks > 10) {
			this.setMode(FlightMode.SOAR);
			this.flapPhase = false;
		}
	}

	/** No intent while airborne: keep going for a moment, then find somewhere to land. */
	private void tickAutoLand(final Flight p) {
		Mob bird = this.mob;
		this.noIntentTicks++;
		Vec3 pos = bird.position();
		Vec3 ahead = pos.add(ObstacleSensor.dir(this.state.heading, 0).scale(6));
		// Give the goals (perch search) a moment first; plain auto-landing is the fallback.
		if (this.noIntentTicks > 30 && this.ticks >= this.nextAutoSearch) {
			this.nextAutoSearch = this.ticks + 20;
			Vec3 spot = this.findLandingBelowAhead();
			if (spot != null) {
				this.landAt(AUTO, spot, Urgency.CALM);
				this.tickLanding(p);
				return;
			}
		}
		// Nothing below to land on yet (deep valley, open water): keep gliding down in wide circles until there is.
		Vec3 aim = this.noIntentTicks > 40
			? new Vec3(pos.x + Math.cos(this.ticks * 0.05) * 6, pos.y - 3.0, pos.z + Math.sin(this.ticks * 0.05) * 6)
			: new Vec3(ahead.x, pos.y - 0.3, ahead.z);
		this.fly(aim, cruise(p, Urgency.CALM), Urgency.CALM, true);
	}

	private @Nullable Vec3 findLandingBelowAhead() {
		Mob bird = this.mob;
		Vec3 pos = bird.position();
		Vec3 fwd = ObstacleSensor.dir(this.state.heading, 0);
		double r = Math.max(2.0, this.turnRadius());
		for (double dist : new double[] {r * 2, r * 3, r * 1.2, 0}) {
			Vec3 at = pos.add(fwd.scale(dist));
			Vec3 spot = Spots.standableBelow(bird.level(), at.x, pos.y + 1, at.z, this.noIntentTicks > 100 ? 64 : 24);
			if (spot != null) {
				return spot;
			}
		}
		return null;
	}

	private void monitorProgress(final double distance, final boolean canFail) {
		if (distance < this.bestDist - 1.0) {
			this.bestDist = distance;
			this.lastProgressTick = this.ticks;
			this.flutterRetried = false;
		}
		int since = this.ticks - this.lastProgressTick;
		// Can't get in by gliding: squeeze through slowly, once per stall. (Retrying every time also wound the clock
		// back every time, so a bird that never got any closer never gave up either.)
		if (since > 100 && !this.flutterRetried && this.mode != FlightMode.FLUTTER) {
			this.flutterRetried = true;
			this.flutterUntil = this.ticks + 30;
			this.lastProgressTick = this.ticks - 50;
		}
		if (canFail && since > 200) {
			this.finish(IntentStatus.FAILED);
		}
	}

	// ---------------------------------------------------------------------------------------------- landing

	private void planLanding() {
		Mob bird = this.mob;
		Vec3 spot = this.target;
		Vec3 pos = bird.position();
		Vec3 from = spot.add(0, 0.5, 0);
		Vec3 toBird = new Vec3(pos.x - spot.x, 0, pos.z - spot.z);
		Vec3 toBirdN = toBird.lengthSqr() > 1.0E-4 ? toBird.normalize() : bird.getLookAngle().reverse();
		double up = 1.6 + this.goArounds * 0.6;
		double out = 4.0 + this.goArounds * 0.8;
		Vec3 best = null;
		double bestScore = -10;
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4;
			Vec3 dir = new Vec3(Math.cos(a), 0, Math.sin(a));
			Vec3 g = spot.add(dir.scale(out)).add(0, up, 0);
			if (ObstacleSensor.clear(bird, from, g) && ObstacleSensor.clear(bird, from.add(0, 0.4, 0), g.add(dir.scale(1.5)))) {
				double score = dir.dot(toBirdN);
				if (score > bestScore) {
					bestScore = score;
					best = dir;
				}
			}
		}
		if (best != null) {
			this.dropIn = false;
			this.laneDir = best;
			this.gate = spot.add(best.scale(out)).add(0, up, 0);
		} else {
			this.dropIn = true;
			this.laneDir = Vec3.ZERO;
			this.gate = spot.add(0, 2.5 + this.goArounds * 0.5, 0);
		}
		double dh = toBird.horizontalDistance();
		boolean inLane = !this.dropIn && dh < 7 && dh > 1.5 && toBird.normalize().dot(this.laneDir) > 0.82 && pos.y - spot.y > -0.5 && pos.y - spot.y < 4;
		this.landPhase = inLane || (dh < 2.5 && !this.dropIn && this.mode == FlightMode.GROUNDED) ? LandPhase.FINAL : LandPhase.APPROACH;
		this.phaseStartTick = this.ticks;
	}

	private void goAround() {
		this.goArounds++;
		if (this.goArounds > MAX_GO_AROUNDS) {
			this.finish(IntentStatus.FAILED);
			return;
		}
		this.planLanding();
		this.landPhase = LandPhase.APPROACH;
		this.climbOutUntil = this.ticks + 30;
		this.flapPhase = true;
		this.phaseTicks = 0;
		if (this.mode.direct() || this.mode == FlightMode.FLARE) {
			this.setMode(FlightMode.FLAP);
			this.state.speed = Math.max(this.state.speed, FabulousBirdsConfig.get().flight.stallSpeed + 0.03);
			this.state.gamma = Math.max(this.state.gamma, 0.2);
		}
	}

	private void tickLanding(final Flight p) {
		Mob bird = this.mob;
		Vec3 spot = this.target;
		Vec3 pos = bird.position();
		double dx = spot.x - pos.x;
		double dy = spot.y - pos.y;
		double dz = spot.z - pos.z;
		double dh = Math.sqrt(dx * dx + dz * dz);
		double d3 = Math.sqrt(dh * dh + dy * dy);
		FlightState s = this.state;
		this.monitorProgress(d3, true);
		if (this.status != IntentStatus.ACTIVE) {
			return;
		}

		switch (this.landPhase) {
			case APPROACH -> {
				Vec3 g = this.gate == null ? spot.add(0, 2, 0) : this.gate;
				double dg = pos.distanceTo(g);
				if (this.circleDownIfHigh(p, g, Math.hypot(g.x - pos.x, g.z - pos.z), pos.y - g.y)) {
					return;
				}
				boolean inLane = !this.dropIn && dh < 7 && dh > 1.2
					&& new Vec3(-dx, 0, -dz).normalize().dot(this.laneDir) > 0.82 && -dy > -0.5 && -dy < 4.5;
				double r = this.turnRadius();
				// Swept past the gate (it is behind now) while heading for the spot: go final from here. Not when flying
				// away from the spot as well (a landing ordered on the way past it): that bird turns back to the gate.
				double vh = s.horizontalSpeed();
				boolean passedGate = dg < 2 * r + 1 && (g.x - pos.x) * s.vx + (g.z - pos.z) * s.vz < 0
					&& dx * s.vx + dz * s.vz > 0.5 * vh * dh;
				if (this.ticks >= this.climbOutUntil && (dg < Math.max(2.5, r) || inLane || passedGate)) {
					this.landPhase = LandPhase.FINAL;
					this.phaseStartTick = this.ticks;
				}
				Urgency u = dg < 10 ? Urgency.CALM : this.urgency;
				this.fly(g, dg < 10 ? Math.max(APPROACH_SPEED + 0.02, cruise(p, Urgency.CALM)) : cruise(p, this.urgency), u, true);
			}
			case FINAL -> {
				if (this.dropIn) {
					Vec3 above = spot.add(0, 2.2, 0);
					if (pos.distanceTo(above) < 1.6 || (dh < 1.2 && dy < 0 && dy > -3.5)) {
						this.enterSettle();
						this.tickSettle(spot);
						return;
					}
					this.fly(above, APPROACH_SPEED + 0.01, Urgency.CALM, false);
					return;
				}
				if (dh > 1.0 && this.circleDownIfHigh(p, spot, dh, -dy)) {
					this.phaseStartTick = this.ticks; // circling down is not the final glide: its time limit starts after
					return;
				}
				// Flare only when lined up with the spot; close but badly off-line means try again.
				double bearingErr = Math.abs(FlightPhysics.wrap(Math.atan2(-dx, dz) - s.heading));
				boolean aligned = bearingErr < 35 * DEG || dh < 1.0;
				if (aligned && (d3 < 1.0 + 8.0 * s.speed || (s.speed < 0.13 && d3 < 2.0))) {
					this.landPhase = LandPhase.FLARE;
					this.phaseStartTick = this.ticks;
				} else if (!aligned && d3 < 2.5 && bearingErr > 60 * DEG) {
					this.goAround();
					return;
				} else if (this.passed(dx, dz, dh) && d3 < 4) {
					this.goAround();
					return;
				}
				if (this.ticks - this.phaseStartTick > 120) {
					this.goAround();
					return;
				}
				this.fly(spot.add(0, 0.25, 0), APPROACH_SPEED, Urgency.CALM, d3 > 3.5);
			}
			case FLARE -> {
				if (d3 < 1.0 || s.speed < 0.1) {
					this.enterSettle();
					this.tickSettle(spot);
					return;
				}
				if (this.passed(dx, dz, dh) && dh > 0.8) {
					this.goAround();
					return;
				}
				this.setMode(FlightMode.FLARE);
				this.debugAim = spot;
				double gammaDes = Math.atan2(dy + 0.25, Math.max(dh, 0.3));
				s.thrust = 0;
				s.dragMul = 3.5;
				s.gammaCmd = FlightPhysics.clamp(gammaDes + 0.35, -0.3, 0.45); // nose up: trade speed for height
				s.bankCmd = FlightPhysics.clamp(this.pursuitBank(p, spot, Urgency.CALM), -20 * DEG, 20 * DEG);
			}
			case SETTLE -> this.tickSettle(spot);
		}
	}

	/**
	 * Too high for a normal glide slope (16°) to {@code point}: circle down around it at gliding speed, the way
	 * birds lose height before landing, instead of diving in fast.
	 */
	private boolean circleDownIfHigh(final Flight p, final Vec3 point, final double dh, final double above) {
		if (above < 1.5 || above < dh * 0.25 + 0.5 || dh > 16) {
			return false;
		}
		Vec3 pos = this.mob.position();
		double r = Math.max(3.0, 1.3 * FlightPhysics.turnRadius(p, APPROACH_SPEED + 0.03, p.maxBankDeg * DEG));
		double angle = Math.atan2(pos.z - point.z, pos.x - point.x) + 0.6;
		Vec3 aim = new Vec3(point.x + Math.cos(angle) * r, pos.y - 2.0, point.z + Math.sin(angle) * r);
		this.fly(aim, APPROACH_SPEED + 0.03, Urgency.CALM, true);
		this.lastProgressTick = this.ticks; // circling down is progress, even if the distance stays the same
		return true;
	}

	private boolean passed(final double dx, final double dz, final double dh) {
		double vh = this.state.horizontalSpeed();
		if (vh < 0.02 || dh < 0.01) {
			return false;
		}
		return (dx * this.state.vx + dz * this.state.vz) / (vh * dh) < -0.2;
	}

	private void enterSettle() {
		this.landPhase = LandPhase.SETTLE;
		this.phaseStartTick = this.ticks;
		this.setMode(FlightMode.SETTLE);
	}

	/**
	 * Whether the bird's body is well over the top of the block {@code spot} is on (as a bird meets it), so that sinking
	 * puts its feet firmly on it, not on the edge it would slip off. Spots not on a block (the air above water, say)
	 * count as soon as the bird is near.
	 */
	private boolean overSupport(final Vec3 spot) {
		BlockPos block = this.spotBlock(spot);
		var level = this.mob.level();
		var shape = BirdShapes.collision(level, block, level.getBlockState(block));
		if (shape.isEmpty()) {
			return Math.hypot(spot.x - this.mob.getX(), spot.z - this.mob.getZ()) < 0.6;
		}
		// Well over it, not just touching the edge: at least 60% of the half body width over the top.
		double inset = this.mob.getBbWidth() * 0.5 * 0.6;
		AABB body = this.mob.getBoundingBox().deflate(inset, 0, inset);
		for (AABB part : shape.toAabbs()) {
			AABB placed = part.move(block);
			if (placed.maxX > body.minX && placed.minX < body.maxX && placed.maxZ > body.minZ && placed.minZ < body.maxZ
				&& placed.maxY > spot.y - 0.3) {
				return true;
			}
		}
		return false;
	}

	private void tickSettle(final Vec3 spot) {
		Vec3 pos = this.mob.position();
		FlightState s = this.state;
		this.setMode(FlightMode.SETTLE);
		this.debugAim = spot;
		double dx = spot.x - pos.x;
		double dz = spot.z - pos.z;
		double dy = spot.y - pos.y;
		double dh = Math.sqrt(dx * dx + dz * dz);
		// Keep drifting in until right over the spot (never slower than 0.02/tick, or it creeps up on it forever).
		double vh = Math.min(0.09, Math.max(dh * 0.3, Math.min(dh, 0.02)));
		s.wantX = dh > 1.0E-3 ? dx / dh * vh : 0;
		s.wantZ = dh > 1.0E-3 ? dz / dh * vh : 0;
		// Stay a little above the top until the body is over what it will stand on, then sink onto it. A fence post is
		// only 4 pixels wide: sinking as soon as the spot is near lets a small bird slip past the edge and slide down
		// the side. Over it: always sink a little, so the feet actually touch down (and the collision registers).
		double vy = !this.overSupport(spot) ? FlightPhysics.clamp((dy + 0.15) * 0.3 + 0.02, -0.06, 0.1)
			: FlightPhysics.clamp(dy * 0.3 - 0.04, -0.08, 0.08);
		s.wantY = vy;
		s.maxAccel = 0.025;
		if (this.ticks - this.phaseStartTick > 60) {
			this.goAround();
		}
	}

	private void tickEntityLanding(final Flight p) {
		Entity c = this.carrier;
		if (c == null || !c.isAlive() || c.level() != this.mob.level()) {
			this.finish(IntentStatus.FAILED);
			return;
		}
		double yaw = (c instanceof net.minecraft.world.entity.LivingEntity le ? le.yBodyRot : c.getYRot()) * DEG;
		// Shoulder point: to the side and just below the top of the carrier, slightly behind.
		double side = this.carrierSide >= 0 ? 0.32 : -0.32;
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		Vec3 back = new Vec3(Math.sin(yaw), 0, -Math.cos(yaw));
		Vec3 shoulder = c.position().add(right.scale(side)).add(back.scale(0.1)).add(0, c.getBbHeight() * 0.72, 0);
		Vec3 carrierVel = c.position().subtract(c.xo, c.yo, c.zo);
		Vec3 pos = this.mob.position();
		double d = pos.distanceTo(shoulder);
		this.target = shoulder;
		this.monitorProgress(d, true);
		if (this.status != IntentStatus.ACTIVE) {
			return;
		}
		double lead = Math.min(10, d / 0.25);
		Vec3 aim = shoulder.add(carrierVel.scale(lead));
		if (d > 3.0) {
			this.fly(aim, d > 8 ? cruise(p, this.urgency) : APPROACH_SPEED + 0.03, d > 8 ? this.urgency : Urgency.CALM, d > 4);
			return;
		}
		// Final metres: flutter in, matching the carrier's motion.
		FlightState s = this.state;
		this.setMode(FlightMode.SETTLE);
		this.debugAim = aim;
		Vec3 delta = aim.subtract(pos);
		double len = delta.length();
		double v = Math.min(0.12, len * 0.35);
		Vec3 want = len > 1.0E-3 ? delta.scale(v / len).add(carrierVel) : carrierVel;
		s.wantX = want.x;
		s.wantY = want.y;
		s.wantZ = want.z;
		s.maxAccel = 0.03;
	}

	// ---------------------------------------------------------------------------------------------- the pilot

	static double cruise(final Flight p, final Urgency u) {
		return p.cruiseSpeeds[u.ordinal()];
	}

	private double maxBank(final Flight p, final Urgency u) {
		return (u.hurried() ? p.maxBankUrgentDeg : p.maxBankDeg) * DEG;
	}

	/** Pure-pursuit bank command toward {@code aim}. */
	private double pursuitBank(final Flight p, final Vec3 aim, final Urgency u) {
		Vec3 pos = this.mob.position();
		FlightState s = this.state;
		double dx = aim.x - pos.x;
		double dz = aim.z - pos.z;
		double dh = Math.sqrt(dx * dx + dz * dz);
		if (dh < 0.05) {
			return 0;
		}
		double err = FlightPhysics.wrap(Math.atan2(-dx, dz) - s.heading);
		double maxBank = this.maxBank(p, u);
		double v = Math.max(s.speed, 0.08);
		// Target inside the turn circle on its side: fly straight first, then come back around.
		double r = FlightPhysics.turnRadius(p, v, maxBank);
		double cx = pos.x + (-Math.cos(s.heading)) * r * Math.signum(err); // centre of the turn circle
		double cz = pos.z + (-Math.sin(s.heading)) * r * Math.signum(err);
		boolean insideCircle = Math.abs(err) > 0.35 && Math.hypot(aim.x - cx, aim.z - cz) < r * 0.9 && dh < 2 * r;
		if (insideCircle) {
			return 0;
		}
		double l = Math.max(dh, 1.0);
		double kappa = Math.abs(err) <= Math.PI / 2 ? 2 * Math.sin(err) / l : 2 * Math.signum(err) / l;
		double omega = v * kappa;
		return FlightPhysics.clamp(Math.atan(omega * v / p.gravity), -maxBank, maxBank);
	}

	/**
	 * The core pilot: steer toward {@code aim} at airspeed {@code vt}. It picks flap / glide / dive, the bank and
	 * the path angle, and handles stalls, obstacles and terrain.
	 */
	private void fly(final Vec3 wanted, final double vt, final Urgency u, final boolean avoidObstacles) {
		Mob bird = this.mob;
		Flight p = FabulousBirdsConfig.get().flight;
		FlightState s = this.state;
		Vec3 aim = this.launchAim(wanted);
		this.debugAim = aim;
		Vec3 pos = bird.position();
		double dx = aim.x - pos.x;
		double dy = aim.y - pos.y;
		double dz = aim.z - pos.z;
		double dh = Math.sqrt(dx * dx + dz * dz);
		double d3 = Math.sqrt(dh * dh + dy * dy);
		s.lift = 0;

		// ---- a wall right in front with the aim beyond it (a bird beside a step or a cliff, its target up behind
		// it): flutter straight up the face until it is over the edge, instead of pressing against it.
		if ((this.mode == FlightMode.TAKEOFF || s.speed < 0.18 || bird.horizontalCollision) && this.wallInTheWay(pos, dx, dz, dh)) {
			this.setMode(FlightMode.FLUTTER);
			this.launchDir = null;
			s.wantX = dx / dh * 0.015; // lean into it a little, so it tops out onto it
			s.wantY = 0.13;
			s.wantZ = dz / dh * 0.015;
			s.maxAccel = 0.04;
			this.flutterUntil = Math.max(this.flutterUntil, this.ticks + 4); // a few more slow beats past the edge
			return;
		}

		// ---- take-off climb
		if (this.mode == FlightMode.TAKEOFF) {
			boolean panic = this.urgencyAtTakeoff == Urgency.PANIC || this.urgencyAtTakeoff == Urgency.URGENT;
			s.thrust = this.thrustCap(p, panic ? p.burstMultiplier : 2.4, Urgency.PANIC);
			s.dragMul = 1.0;
			boolean cramped = this.sensor.up < 2.0;
			s.gammaCmd = this.launchDir != null ? Math.min(this.launchGamma, this.modeTicks < 8 ? 50 * DEG : 30 * DEG)
				: cramped ? 0.1 : (this.modeTicks < 8 ? 50 * DEG : 30 * DEG);
			if (this.ticks < this.waterRunUntil) {
				s.gammaCmd = Math.min(s.gammaCmd, (4 + this.modeTicks * 1.5) * DEG); // running over the water, then up
				if (bird.isInWater() && bird.level() instanceof ServerLevel level && (this.ticks & 1) == 0) {
					level.sendParticles(ParticleTypes.SPLASH, bird.getX(), bird.getY() + 0.1, bird.getZ(), 3, 0.1, 0.02, 0.1, 0.1);
				}
			}
			if (s.speed < p.stallSpeed + 0.03) {
				s.gammaCmd = Math.min(s.gammaCmd, 0.15); // losing speed: flatten out before it stalls
			}
			s.bankCmd = FlightPhysics.clamp(this.pursuitBank(p, aim, u), -20 * DEG, 20 * DEG);
			boolean running = this.ticks < this.waterRunUntil && bird.isInWater();
			if (!running && (this.modeTicks >= 6 && (this.sensor.ground > 2.5 || s.speed > 0.24)) || this.modeTicks > 30) {
				this.setMode(FlightMode.FLAP);
				this.flapPhase = true;
				this.phaseTicks = 0;
			}
			return;
		}

		// ---- confined space: slow, agile flapping
		boolean confined = avoidObstacles && this.sensor.forward < 2.0 && this.sensor.left < 2.0 && this.sensor.right < 2.0;
		if (this.flutterUntil > this.ticks || confined) {
			if (confined) {
				this.flutterUntil = Math.max(this.flutterUntil, this.ticks + 10);
			}
			this.setMode(FlightMode.FLUTTER);
			double v = Math.min(0.14, d3 * 0.3);
			s.wantX = d3 > 1.0E-3 ? dx / d3 * v : 0;
			s.wantY = d3 > 1.0E-3 ? dy / d3 * v : 0;
			s.wantZ = d3 > 1.0E-3 ? dz / d3 * v : 0;
			s.maxAccel = 0.03;
			return;
		}
		if (this.mode == FlightMode.HOVER && s.speed < p.stallSpeed + 0.02 && this.hoverTicks <= p.maxHoverTicks) {
			// Recovering from a low stall: build up forward speed while the wings hold us up.
			double ax = dh > 0.01 ? dx / dh : -Math.sin(s.heading);
			double az = dh > 0.01 ? dz / dh : Math.cos(s.heading);
			s.wantX = ax * 0.15;
			s.wantY = 0.01;
			s.wantZ = az * 0.15;
			s.maxAccel = 0.02;
			return;
		}
		if (this.mode == FlightMode.FLUTTER || this.mode == FlightMode.HOVER || this.mode == FlightMode.SETTLE) {
			// Leaving a direct mode: carry the current velocity into flapping flight.
			this.setMode(FlightMode.FLAP);
			this.flapPhase = true;
			this.phaseTicks = 0;
			s.speed = Math.max(s.speed, p.stallSpeed + 0.02);
		}

		// ---- stall
		if (s.speed < p.stallSpeed && this.mode != FlightMode.FLARE) {
			if (this.sensor.ground < 2.0 && this.hoverCooldownUntil < this.ticks) {
				this.setMode(FlightMode.HOVER);
				s.wantX = s.vx * 0.5;
				s.wantY = 0.02;
				s.wantZ = s.vz * 0.5;
				s.maxAccel = 0.02;
				return;
			}
			this.setMode(FlightMode.STALL);
		}
		if (this.mode == FlightMode.STALL) {
			s.gammaCmd = -30 * DEG;
			s.thrust = s.stamina > 0.1 ? 1.5 : 0;
			s.dragMul = 1.0;
			s.bankCmd = 0;
			if (s.speed > p.stallSpeed + 0.05) {
				this.setMode(FlightMode.FLAP);
				this.flapPhase = true;
				this.phaseTicks = 0;
			}
			return;
		}

		// ---- steering
		double maxBank = this.maxBank(p, u);
		double bankCmd = this.pursuitBank(p, aim, u);
		double gammaDes = Math.atan2(dy, Math.max(dh, 0.5));
		double maxClimb = (u == Urgency.PANIC && s.stamina > 0.2) ? 40 * DEG : 22 * DEG;
		double r = FlightPhysics.turnRadius(p, Math.max(s.speed, 0.12), maxBank);
		boolean steep = (gammaDes > maxClimb || gammaDes < -40 * DEG) && dh < 2 * r + 2;
		if (steep) {
			// Too steep to fly straight at: spiral up or down around it.
			double err = FlightPhysics.wrap(Math.atan2(-dx, dz) - s.heading);
			bankCmd = maxBank * 0.85 * (err >= 0 ? 1 : -1);
		}
		gammaDes = FlightPhysics.clamp(gammaDes, -35 * DEG, maxClimb);

		boolean forceFlap = false;
		boolean brake = false;
		if (avoidObstacles) {
			double fwd = this.sensor.forward;
			double range = this.sensor.forwardRange;
			if (fwd < range && fwd < d3 - 0.5) {
				double k = 1.0 - fwd / range;
				double side = this.sensor.right >= this.sensor.left ? 1 : -1;
				double urgentBank = p.maxBankUrgentDeg * DEG;
				bankCmd = bankCmd + (side * urgentBank - bankCmd) * Math.min(1.0, k * 1.5);
				maxBank = urgentBank;
				if (this.sensor.up > 2.5 && (dy > -1 || this.sensor.downForward < range * 0.5)) {
					gammaDes = Math.max(gammaDes, 15 * DEG * k);
					forceFlap = true;
				}
				if (fwd < 1.5 + s.speed * 6 && s.speed > 0.15) {
					brake = true;
				}
				if (fwd < 1.0) {
					this.flutterUntil = this.ticks + 30;
				}
			}
			// Keep clear of the ground and of terrain rising ahead (not when the target itself is down there).
			boolean targetLow = dy < -1.0 && dh < 6;
			if (!targetLow && (this.sensor.downForward < this.sensor.forwardRange * 0.45 || this.sensor.ground < 1.2)) {
				gammaDes = Math.max(gammaDes, 12 * DEG);
				forceFlap = true;
			}
		}
		s.bankCmd = bankCmd;
		this.currentMaxBank = maxBank;

		// ---- power: glide when the aim is below the glide path, otherwise bound (flap / glide phases)
		double gN = FlightPhysics.glideAngle(p, s.speed);
		if (gammaDes < gN - 0.05 && !forceFlap) {
			boolean dive = gammaDes < -30 * DEG && u.hurried();
			if (this.mode != FlightMode.SOAR) {
				this.setMode(dive ? FlightMode.DIVE : FlightMode.GLIDE);
			}
			if (this.flapPhase) {
				this.flapPhase = false;
				this.phaseTicks = 0;
				this.dirty = true;
			}
			s.thrust = 0;
			s.gammaCmd = Math.max(gammaDes, dive ? -70 * DEG : -35 * DEG);
			// Air brake: wings and tail spread, legs down.
			s.dragMul = dive ? 0.6 : 1.0 + FlightPhysics.clamp((s.speed - vt - 0.01) * 40, 0, 3.0);
		} else {
			// Bounding flight: a power stroke (level thrust + a fixed surplus) until above the target speed, then a
			// glide until below it. The speed hysteresis band sets the rhythm (about 10 ticks per phase).
			double tLevel = FlightPhysics.thrustFor(p, s.speed, gammaDes);
			double tReq = tLevel + (vt - s.speed) * 0.15 / p.flapAccel;
			double band = u == Urgency.CALM ? 0.035 : 0.025;
			if (this.flapPhase) {
				if (this.phaseTicks >= 6 && s.speed > vt + band && !forceFlap && tReq < 1.2) {
					this.flapPhase = false;
					this.phaseTicks = 0;
					this.dirty = true;
				}
			} else if (this.phaseTicks >= 4 && (s.speed < vt - band || forceFlap || tReq > 1.5)) {
				this.flapPhase = true;
				this.phaseTicks = 0;
				this.dirty = true;
			}
			this.setMode(this.flapPhase ? FlightMode.FLAP : FlightMode.GLIDE);
			double surplus = u.hurried() ? 0.9 : 0.6;
			s.thrust = this.flapPhase ? this.thrustCap(p, FlightPhysics.clamp(Math.max(tLevel, tReq) + surplus, 0.4, 3.5), u) : 0;
			s.gammaCmd = FlightPhysics.clamp(gammaDes + (this.flapPhase ? 0.03 : -0.03), -25 * DEG, maxClimb);
			s.dragMul = 1.0;
		}
		if (brake) {
			s.thrust = 0;
			s.dragMul = Math.max(s.dragMul, 2.5);
		}
	}

	private double currentMaxBank = 45 * DEG;

	private double thrustCap(final Flight p, final double thrust, final Urgency u) {
		double max;
		if (this.state.stamina < 0.05) {
			max = 0.5;
		} else if (this.state.stamina < 0.2) {
			max = 1.2;
		} else if (u == Urgency.PANIC) {
			max = p.burstMultiplier;
		} else {
			max = 1.6 + 0.3 * u.ordinal();
		}
		return Math.min(thrust, max);
	}

	// =====================================================================================================
	// Physics adapter (replaces LivingEntity.travel while airborne)
	// =====================================================================================================

	/** @return true if this tick's movement was handled (vanilla travel must be skipped). */
	public boolean travel() {
		if ((this.mode == FlightMode.SWIM || this.mode == FlightMode.PLUNGE) && this.swimmer() && this.mob.isInWater()) {
			return this.travelWater();
		}
		if (!this.mode.airborne()) {
			return false;
		}
		Mob bird = this.mob;
		Flight p = FabulousBirdsConfig.get().flight;
		FlightState s = this.state;
		Vec3 pos = bird.position();

		// Teleported (to the owner, /tp, chunk reload): start over from what we see.
		if (this.lastPos != null && pos.distanceToSqr(this.lastPos) > 6.25) {
			this.resync();
			if (!this.mode.airborne()) {
				return false;
			}
		}
		// External forces since our last tick (lead pull, knockback, pushes): fold them into the state.
		Vec3 dm = bird.getDeltaMovement();
		double ex = dm.x - this.lastSetX;
		double ey = dm.y - this.lastSetY;
		double ez = dm.z - this.lastSetZ;
		double e2 = ex * ex + ey * ey + ez * ez;
		if (e2 > 1.0E-4) {
			double bank = s.bank;
			s.fromVelocity(s.vx + ex, s.vy + ey, s.vz + ez);
			s.bank = bank;
			if (e2 > 0.0225 && this.mode != FlightMode.TAKEOFF) {
				this.stumble(6);
			}
		}

		double speedBefore = s.speed;
		double staminaBefore = s.stamina;
		if (this.mode.direct()) {
			double cost = switch (this.mode) {
				case HOVER -> s.wantY >= 0 ? 0.008 : 0.004;
				case FLUTTER -> 0.004;
				default -> 0.002;
			};
			FlightPhysics.stepDirect(s, cost);
		} else {
			double maxBank = this.mode == FlightMode.TAKEOFF ? 20 * DEG
				: (this.mode == FlightMode.FLARE ? 25 * DEG : this.currentMaxBank);
			FlightPhysics.step(s, p, maxBank);
		}
		if (s.stamina < staminaBefore) {
			// Species differ in how long they can keep flapping (small birds: far longer). Big sky flocks travel on
			// high winds and updrafts and never tire: they stay up until they despawn.
			double scale = bird instanceof com.example.fabulousbirds.FabulousBird fb && fb.fabulousbirds$brain().skyFlock ? 0.0
				: com.example.fabulousbirds.Birds.profile(bird).staminaScale();
			s.stamina = staminaBefore - (staminaBefore - s.stamina) * scale;
		}

		bird.move(MoverType.SELF, new Vec3(s.vx, s.vy, s.vz));
		Vec3 actual = bird.position().subtract(pos);
		if (bird.horizontalCollision) {
			// Bumped into something sideways: lose most of the way along, but keep the climb (a bird going up a wall
			// face lost 40% of it every tick it touched the wall).
			double bank = s.bank;
			s.fromVelocity(actual.x * 0.6, actual.y, actual.z * 0.6);
			s.bank = bank * 0.5;
			if (speedBefore > 0.25 && this.mode != FlightMode.STUMBLE) {
				this.stumble(8);
			}
		}
		if (bird.verticalCollision) {
			if (bird.verticalCollisionBelow) {
				this.touchdown(speedBefore);
			} else if (s.vy > 0) {
				double bank = s.bank;
				s.fromVelocity(s.vx, 0, s.vz);
				s.bank = bank;
			}
		}

		if (this.mode.airborne()) {
			bird.setDeltaMovement(s.vx, s.vy, s.vz);
			float yaw = (float) (s.heading / DEG);
			bird.setYRot(yaw);
			bird.yBodyRot = yaw;
			bird.setXRot((float) FlightPhysics.clamp(-Math.toDegrees(s.gamma) * 0.6, -25, 25));
			bird.setSpeed((float) s.speed);
		}
		Vec3 set = bird.getDeltaMovement();
		this.lastSetX = set.x;
		this.lastSetY = set.y;
		this.lastSetZ = set.z;
		this.lastPos = bird.position();
		bird.resetFallDistance();
		if (FabulousBirdsConfig.get().network.steppedPositionSync) {
			bird.syncPosition = true;
		}
		if (this.probe != null) {
			this.probe.sample(this, bird);
		}
		return true;
	}

	/** Called for grounded / passive birds too, so the probe keeps recording on the ground. */
	public void afterVanillaTravel() {
		Mob bird = this.mob;
		Vec3 dm = bird.getDeltaMovement();
		this.lastSetX = dm.x;
		this.lastSetY = dm.y;
		this.lastSetZ = dm.z;
		this.lastPos = bird.position();
		if (this.probe != null) {
			this.probe.sample(this, bird);
		}
	}

	private void stumble(final int ticks) {
		this.stumbleTicks = ticks;
		this.setMode(FlightMode.STUMBLE);
	}

	private void touchdown(final double speedBefore) {
		if (this.mode == FlightMode.TAKEOFF && this.modeTicks < 4) {
			return;
		}
		boolean landingIntent = this.status != IntentStatus.ACTIVE || this.kind == IntentKind.LAND_AT || this.kind == IntentKind.WALK_TO
			|| this.kind == IntentKind.NONE;
		boolean slow = speedBefore < 0.2 || this.mode == FlightMode.SETTLE || this.mode == FlightMode.FLARE
			|| this.mode == FlightMode.HOVER || this.mode == FlightMode.STALL || this.mode == FlightMode.FLUTTER;
		if (landingIntent || slow) {
			this.setMode(FlightMode.GROUNDED);
			this.state.speed = 0;
			this.state.bank = 0;
			this.state.gamma = 0;
			this.mob.setDeltaMovement(this.state.vx * 0.3, 0, this.state.vz * 0.3);
			this.state.vx = 0;
			this.state.vy = 0;
			this.state.vz = 0;
			this.mob.setXRot(0);
			if (this.status == IntentStatus.ACTIVE && this.kind == IntentKind.LAND_AT) {
				Vec3 pos = this.mob.position();
				double dh = Math.hypot(pos.x - this.target.x, pos.z - this.target.z);
				if (dh < 0.9 && Math.abs(pos.y - this.target.y) < 0.6) {
					this.finish(IntentStatus.DONE);
				}
			}
			if (this.owner == AUTO) {
				this.clearInternal();
			}
		} else {
			// Too fast to land and no landing wanted: skim off the surface.
			this.state.fromVelocity(this.state.vx * 0.8, 0.06, this.state.vz * 0.8);
			this.flapPhase = true;
			this.phaseTicks = 0;
			this.setMode(FlightMode.FLAP);
		}
	}
}
