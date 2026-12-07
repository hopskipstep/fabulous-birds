package com.example.fabulousbirds.world;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Groups wild parrots into flocks every 10 ticks.
 *
 * <ul>
 *   <li>Each bird keeps its 7 nearest neighbours within {@code radius}. A fixed number of neighbours
 *       (topological, as in starling flocks) keeps the boids cost per bird constant.</li>
 *   <li>Flocks are the connected components of that neighbour graph.</li>
 *   <li>The leader is the boldest member. It keeps the role across rebuilds while it stays in the flock.</li>
 * </ul>
 */
public final class FlockManager {
	public static final class Flock {
		private final int id;
		private final List<Mob> members = new ArrayList<>();
		private Mob leader;

		Flock(final int id, final Mob leader) {
			this.id = id;
			this.leader = leader;
		}

		public int id() {
			return this.id;
		}

		public int size() {
			return this.members.size();
		}

		public Mob leader() {
			return this.leader;
		}

		public List<Mob> members() {
			return this.members;
		}

		public Vec3 centroid() {
			double x = 0;
			double y = 0;
			double z = 0;
			for (Mob p : this.members) {
				x += p.getX();
				y += p.getY();
				z += p.getZ();
			}
			int n = Math.max(1, this.members.size());
			return new Vec3(x / n, y / n, z / n);
		}
	}

	private record Seen(Mob bird, long tick) {
	}

	private final Int2ObjectOpenHashMap<Seen> reported = new Int2ObjectOpenHashMap<>();
	private final List<Flock> flocks = new ArrayList<>();
	private int nextFlockId = 1;
	private int airborneCount;
	private int airborneCounting;
	private long lastRebuild = Long.MIN_VALUE / 2;

	/** Every server-side parrot reports in once per tick (from its aiStep). */
	public void report(final Mob bird, final long now) {
		this.reported.put(bird.getId(), new Seen(bird, now));
		BirdFlightControl flight = ((FabulousBird) bird).fabulousbirds$flight();
		if (flight != null && flight.airborne()) {
			this.airborneCounting++;
		}
	}

	/** Airborne birds counted over the last tick (for {@code max_active_flight_birds}). */
	public int airborneCount() {
		return this.airborneCount;
	}

	public Collection<Mob> birds() {
		List<Mob> list = new ArrayList<>(this.reported.size());
		for (Seen s : this.reported.values()) {
			list.add(s.bird);
		}
		return list;
	}

	public List<Flock> flocks() {
		return this.flocks;
	}

	public void tick(final long now) {
		this.airborneCount = this.airborneCounting;
		this.airborneCounting = 0;
		if (now - this.lastRebuild < 10) {
			return;
		}
		this.lastRebuild = now;
		this.reported.values().removeIf(s -> now - s.tick > 20 || !s.bird.isAlive() || s.bird.isRemoved());
		this.rebuild(now);
	}

	private void rebuild(final long now) {
		FabulousBirdsConfig.Data cfg = FabulousBirdsConfig.get();
		List<Mob> wild = new ArrayList<>();
		for (Seen s : this.reported.values()) {
			Mob p = s.bird;
			BirdBrain brain = ((FabulousBird) p).fabulousbirds$brain();
			brain.neighbours.clear();
			if (cfg.behaviours.flocking && !Birds.isTame(p) && !p.isPassenger() && !p.isLeashed() && !brain.flockExcluded
				&& !this.goesAlone(p, brain, now)) {
				wild.add(p);
			} else {
				brain.flock = null;
			}
		}

		double radius = cfg.flocking.radius;
		double r2 = radius * radius;
		int k = cfg.flocking.neighbours;
		Long2ObjectOpenHashMap<List<Mob>> cells = new Long2ObjectOpenHashMap<>();
		for (Mob p : wild) {
			cells.computeIfAbsent(cell(p.getX(), p.getY(), p.getZ(), radius), key -> new ArrayList<>()).add(p);
		}

		// Nearest-k neighbours, then union-find over the (symmetrised) edges.
		int n = wild.size();
		Int2ObjectOpenHashMap<Integer> index = new Int2ObjectOpenHashMap<>();
		for (int i = 0; i < n; i++) {
			index.put(wild.get(i).getId(), Integer.valueOf(i));
		}
		int[] parent = new int[n];
		for (int i = 0; i < n; i++) {
			parent[i] = i;
		}
		List<Mob> candidates = new ArrayList<>();
		for (int i = 0; i < n; i++) {
			Mob p = wild.get(i);
			candidates.clear();
			int cx = (int) Math.floor(p.getX() / radius);
			int cy = (int) Math.floor(p.getY() / radius);
			int cz = (int) Math.floor(p.getZ() / radius);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						List<Mob> list = cells.get(key(cx + dx, cy + dy, cz + dz));
						if (list == null) {
							continue;
						}
						for (Mob q : list) {
							if (q != p && q.getType() == p.getType() && q.distanceToSqr(p) < r2 // flocks are one species,
								&& sameSkyFlock(((FabulousBird) q).fabulousbirds$brain(), ((FabulousBird) p).fabulousbirds$brain())) {
								candidates.add(q);
							}
						}
					}
				}
			}
			candidates.sort((a, b) -> Double.compare(a.distanceToSqr(p), b.distanceToSqr(p)));
			BirdBrain brain = ((FabulousBird) p).fabulousbirds$brain();
			for (int j = 0; j < Math.min(k, candidates.size()); j++) {
				Mob q = candidates.get(j);
				brain.neighbours.add(q);
				union(parent, i, index.get(q.getId()));
			}
		}

		// Components -> flocks; keep a previous leader if it is still in the component.
		Int2ObjectOpenHashMap<List<Mob>> groups = new Int2ObjectOpenHashMap<>();
		for (int i = 0; i < n; i++) {
			groups.computeIfAbsent(find(parent, i), key -> new ArrayList<>()).add(wild.get(i));
		}
		this.flocks.clear();
		for (List<Mob> members : groups.values()) {
			Mob leader = null;
			Flock previous = null;
			for (Mob p : members) {
				Flock f = ((FabulousBird) p).fabulousbirds$brain().flock;
				if (f != null && members.contains(f.leader)) {
					previous = f;
					leader = f.leader;
					break;
				}
			}
			if (leader == null) {
				float best = -1;
				for (Mob p : members) {
					float b = ((FabulousBird) p).fabulousbirds$brain().boldness(p.getRandom());
					if (b > best) {
						best = b;
						leader = p;
					}
				}
			}
			Flock flock = new Flock(previous != null ? previous.id : this.nextFlockId++, leader);
			flock.members.addAll(members);
			this.flocks.add(flock);
			for (Mob p : members) {
				((FabulousBird) p).fabulousbirds$brain().flock = flock;
			}
		}
	}

	/**
	 * Gulls don't stick with a flock for long: now and then one goes off on its own for 30–90 s, then it may join
	 * whichever flock it meets.
	 */
	private boolean goesAlone(final Mob bird, final BirdBrain brain, final long now) {
		double chance = Birds.profile(bird).flockLeaveChance();
		if (chance <= 0) {
			return false;
		}
		if (now < brain.lonerUntil) {
			return true;
		}
		if (brain.flock != null && brain.flock.size() > 1 && bird.getRandom().nextDouble() < chance) {
			brain.lonerUntil = now + 600 + bird.getRandom().nextInt(1200);
			return true;
		}
		return false;
	}

	public @Nullable Flock flockOf(final Mob bird) {
		return ((FabulousBird) bird).fabulousbirds$brain().flock;
	}

	/** Normal birds flock with normal birds; sky-flock birds only with their own sky flock (same spawn point). */
	private static boolean sameSkyFlock(final BirdBrain a, final BirdBrain b) {
		return a.skyFlock == b.skyFlock && (!a.skyFlock || java.util.Objects.equals(a.skyAnchor, b.skyAnchor));
	}

	private static int find(final int[] parent, int i) {
		while (parent[i] != i) {
			parent[i] = parent[parent[i]];
			i = parent[i];
		}
		return i;
	}

	private static void union(final int[] parent, final int a, final int b) {
		int ra = find(parent, a);
		int rb = find(parent, b);
		if (ra != rb) {
			parent[ra] = rb;
		}
	}

	private static long cell(final double x, final double y, final double z, final double size) {
		return key((int) Math.floor(x / size), (int) Math.floor(y / size), (int) Math.floor(z / size));
	}

	private static long key(final int x, final int y, final int z) {
		return ((long) x & 0x1FFFFF) | (((long) y & 0x1FFFFF) << 21) | (((long) z & 0x1FFFFF) << 42);
	}
}
