package com.example.fabulousbirds.ai;

import com.example.fabulousbirds.world.FlockManager;
import com.example.fabulousbirds.world.RoutineClock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Per-parrot memory for the goals: boldness, roost site, perch claim, startle state, flock membership. */
public final class BirdBrain {
	/** 0..1, persistent personality: bold birds lead flocks and tolerate players closer. */
	private float boldness = -1;
	/** Remembered roost (site fidelity), block the bird stands on. */
	public @Nullable BlockPos roostHome;
	/** Gametests set this to switch off the bird's own goals and drive the flight API directly. */
	public boolean testHarness;
	/** Gametests keep a bird out of flocks with this. */
	public boolean flockExcluded;
	/** Gone off on its own (species with a flock leave chance, see BirdProfile): not in any flock until this tick. */
	public long lonerUntil;
	/** Gametests force a phase of day through this. */
	public RoutineClock.@Nullable Phase phaseOverride;

	// ---- startle
	public long startledAt = Long.MIN_VALUE / 2;
	public Vec3 startleFrom = Vec3.ZERO;
	public long startleCooldownUntil;

	// ---- perch
	/** Block whose top the bird is heading to / standing on. */
	public @Nullable BlockPos perch;
	public long perchedSince;
	public long nextPerchSearch;
	public long perchUntil;

	// ---- flock (written by FlockManager)
	public FlockManager.@Nullable Flock flock;
	public final List<Mob> neighbours = new ArrayList<>();
	public long leaderTookOffAt = Long.MIN_VALUE / 2;
	public int followDelay;

	// ---- idle / foraging
	/** After a perch-idle session ends, other goals (wander, soar, forage) get a window until this tick. */
	public long idleCooldownUntil;
	/** The bird is running a ground-forage session (followers join their foraging leader). */
	public boolean foraging;

	// ---- misc cooldowns
	public long nextSoarCheck;
	public long nextForageCheck;
	/** Seed eating: next search tick, seeds eaten this meal, and a seed the bird could not reach (ignored until then). */
	public long nextSeedCheck;
	/** One of a big sky flock: never lands, roams high around {@link #skyAnchor} until it despawns. Saved. */
	public boolean skyFlock;
	public @Nullable Vec3 skyAnchor;
	/** A sky-flock bird that has seen the night: it keeps leaving (despawning) even once it is day again. Saved. */
	public boolean skyLeaving;
	public int seedsEaten;
	public java.util.@Nullable UUID unreachableSeed;
	public long unreachableSeedUntil;
	/** Failed approaches to {@link #failedSeed} (a botched landing is retried; the third failure gives up). */
	public java.util.@Nullable UUID failedSeed;
	public int seedFailures;
	public long ownerIdleSince = Long.MIN_VALUE / 2;
	public long nextShoulderTry;

	// ---- landing spots that could not be reached (flight.skip_unreachable): skipped by the perch search until the tick stored
	private static final int MAX_UNREACHABLE = 8;
	private final List<BlockPos> unreachable = new ArrayList<>();
	private final List<Long> unreachableUntil = new ArrayList<>();

	public void markUnreachable(final BlockPos block, final long until) {
		int i = this.unreachable.indexOf(block);
		if (i < 0) {
			if (this.unreachable.size() >= MAX_UNREACHABLE) {
				this.unreachable.removeFirst();
				this.unreachableUntil.removeFirst();
			}
			this.unreachable.add(block.immutable());
			this.unreachableUntil.add(until);
		} else {
			this.unreachableUntil.set(i, until);
		}
	}

	public boolean isUnreachable(final BlockPos block, final long now) {
		int i = this.unreachable.indexOf(block);
		return i >= 0 && now < this.unreachableUntil.get(i);
	}

	/** The places still avoided (for the path overlay). */
	public List<BlockPos> unreachable(final long now) {
		List<BlockPos> out = new ArrayList<>();
		for (int i = 0; i < this.unreachable.size(); i++) {
			if (now < this.unreachableUntil.get(i)) {
				out.add(this.unreachable.get(i));
			}
		}
		return out;
	}

	/** Gametests pin the flock leader through this. */
	public void setBoldness(final float boldness) {
		this.boldness = boldness;
	}

	public float boldness(final RandomSource random) {
		if (this.boldness < 0) {
			this.boldness = random.nextFloat();
		}
		return this.boldness;
	}

	public boolean startled(final long now) {
		return now - this.startledAt < 80;
	}

	public boolean isFollower(final Mob self) {
		return this.flock != null && this.flock.size() > 1 && this.flock.leader() != self;
	}

	public void save(final ValueOutput output) {
		ValueOutput out = output.child("fabulousbirds");
		if (this.boldness >= 0) {
			out.putFloat("boldness", this.boldness);
		}
		if (this.roostHome != null) {
			out.store("roost", BlockPos.CODEC, this.roostHome);
		}
		if (this.skyFlock) {
			out.putBoolean("sky_flock", true);
			if (this.skyAnchor != null) {
				out.store("sky_anchor", Vec3.CODEC, this.skyAnchor);
			}
			if (this.skyLeaving) {
				out.putBoolean("sky_leaving", true);
			}
		}
	}

	public void load(final ValueInput input) {
		input.child("fabulousbirds").ifPresent(in -> {
			this.boldness = in.getFloatOr("boldness", -1);
			this.roostHome = in.read("roost", BlockPos.CODEC).orElse(null);
			this.skyFlock = in.getBooleanOr("sky_flock", false);
			this.skyAnchor = in.read("sky_anchor", Vec3.CODEC).orElse(null);
			this.skyLeaving = in.getBooleanOr("sky_leaving", false);
		});
	}
}
