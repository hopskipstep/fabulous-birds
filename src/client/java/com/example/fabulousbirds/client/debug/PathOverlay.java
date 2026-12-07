package com.example.fabulousbirds.client.debug;

import com.example.fabulousbirds.flight.BirdFlightControl.IntentKind;
import com.example.fabulousbirds.flight.BirdFlightControl.IntentStatus;
import com.example.fabulousbirds.flight.BirdFlightControl.LandPhase;
import com.example.fabulousbirds.flight.FlightMode;
import com.example.fabulousbirds.flight.Urgency;
import com.example.fabulousbirds.net.BirdPathDebugPayload;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Client side of {@code /fabulousbirds debug paths}: draws each nearby bird's flight with vanilla gizmos, once per
 * client tick (they stay on screen until the next one).
 *
 * <ul>
 *   <li>trail: the last {@link #TRAIL_TICKS} ticks of flight, coloured by flight mode;</li>
 *   <li>intent: an arrow to where it is going, the landing approach (gate, then the lane down to the spot), orbit
 *       circles, the flocking steer vector;</li>
 *   <li>aim: the thin white line to the point the autopilot steered for this tick;</li>
 *   <li>red crosses on landing spots it gave up on (avoided for a minute);</li>
 *   <li>a label: mode, speed, stamina; intent, landing phase, distance; who asked for it and the running goals.</li>
 * </ul>
 */
public final class PathOverlay {
	public static final int TRAIL_TICKS = 200;
	private static final int STALE_TICKS = 20;

	private static final class Track {
		BirdPathDebugPayload.Entry info;
		long seen;
		final ArrayDeque<Point> trail = new ArrayDeque<>();
	}

	private record Point(Vec3 pos, int color, long time) {
	}

	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	private static boolean enabled;

	private PathOverlay() {
	}

	public static boolean enabled() {
		return enabled;
	}

	public static void receive(final BirdPathDebugPayload payload, final Minecraft client) {
		enabled = payload.enabled();
		if (!enabled || client.level == null) {
			TRACKS.clear();
			return;
		}
		long now = client.level.getGameTime();
		for (BirdPathDebugPayload.Entry e : payload.entries()) {
			Track t = TRACKS.computeIfAbsent(e.entityId(), id -> new Track());
			t.info = e;
			t.seen = now;
		}
	}

	public static void reset() {
		enabled = false;
		TRACKS.clear();
	}

	/** End of the client tick (inside the per-tick gizmo collection). */
	public static void tick(final Minecraft client) {
		ClientLevel level = client.level;
		if (!enabled || level == null || !level.tickRateManager().runsNormally()) {
			return; // frozen: the last tick's drawing stays on screen
		}
		long now = level.getGameTime();
		Iterator<Map.Entry<Integer, Track>> it = TRACKS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, Track> me = it.next();
			Track t = me.getValue();
			Entity bird = level.getEntity(me.getKey());
			if (bird == null || bird.isRemoved() || now - t.seen > STALE_TICKS) {
				it.remove();
				continue;
			}
			record(t, bird, now);
			draw(level, t, bird);
		}
	}

	private static void record(final Track t, final Entity bird, final long now) {
		Vec3 centre = centre(bird);
		Point last = t.trail.peekLast();
		if (last == null || last.pos.distanceToSqr(centre) > 0.0025 || now - last.time > 10) {
			t.trail.addLast(new Point(centre, modeColor(mode(t.info)), now));
		}
		while (!t.trail.isEmpty() && now - t.trail.peekFirst().time > TRAIL_TICKS) {
			t.trail.removeFirst();
		}
	}

	// ------------------------------------------------------------------------------------------------ drawing

	private static void draw(final ClientLevel level, final Track t, final Entity bird) {
		BirdPathDebugPayload.Entry e = t.info;
		Vec3 pos = centre(bird);

		Point prev = null;
		for (Point p : t.trail) {
			if (prev != null && prev.pos.distanceToSqr(p.pos) < 16) { // no line across a teleport
				Gizmos.line(prev.pos, p.pos, prev.color, 2.5F).setAlwaysOnTop();
			}
			prev = p;
		}

		IntentKind kind = enumAt(IntentKind.values(), e.kind(), IntentKind.NONE);
		IntentStatus status = enumAt(IntentStatus.values(), e.status(), IntentStatus.IDLE);
		boolean active = status == IntentStatus.ACTIVE;
		Vec3 target = e.target();
		if (active) {
			switch (kind) {
				case FLY_TO -> {
					Gizmos.arrow(pos, target, Colors.FLY_TO, 2.0F).setAlwaysOnTop();
					marker(target, 0.15, Colors.FLY_TO);
				}
				case LAND_AT, WALK_TO -> {
					int c = kind == IntentKind.WALK_TO ? Colors.WALK : Colors.LAND;
					LandPhase phase = e.landPhase() < 0 ? null : enumAt(LandPhase.values(), e.landPhase(), LandPhase.APPROACH);
					if (e.gate() != null) {
						marker(e.gate(), 0.2, Colors.GATE);
						Gizmos.line(e.gate(), target, Colors.LANE, 2.0F).setAlwaysOnTop();
					}
					if (phase == LandPhase.APPROACH && e.gate() != null) {
						Gizmos.arrow(pos, e.gate(), Colors.GATE, 2.0F).setAlwaysOnTop();
					} else {
						Gizmos.arrow(pos, target, c, 2.0F).setAlwaysOnTop();
					}
					marker(target, 0.25, c);
				}
				case LAND_ON_ENTITY -> {
					Gizmos.arrow(pos, target, Colors.LAND, 2.0F).setAlwaysOnTop();
					marker(target, 0.25, Colors.LAND);
				}
				case ORBIT, HOLD -> {
					int c = kind == IntentKind.ORBIT ? Colors.ORBIT : Colors.HOLD;
					if (e.circle() > 0) {
						Gizmos.circle(target, e.circle(), GizmoStyle.stroke(c, 2.0F)).setAlwaysOnTop();
						if (!Float.isNaN(e.circleTopY()) && e.circleTopY() > target.y + 1) {
							Vec3 top = new Vec3(target.x, e.circleTopY(), target.z);
							Gizmos.circle(top, e.circle(), GizmoStyle.stroke(Colors.dim(c), 1.0F)).setAlwaysOnTop();
							Gizmos.line(target, top, Colors.dim(c), 1.0F).setAlwaysOnTop();
						}
					}
					marker(target, 0.12, c);
				}
				case STEER -> {
					Vec3 v = e.steer();
					if (v.lengthSqr() > 1.0E-6) {
						Gizmos.arrow(pos, pos.add(v.scale(10)), Colors.STEER, 2.0F).setAlwaysOnTop();
					}
				}
				default -> {
				}
			}
		}
		for (net.minecraft.core.BlockPos b : e.unreachable()) {
			// A red cross on top of each landing spot it gave up on.
			double y = b.getY() + 1.02;
			Gizmos.line(new Vec3(b.getX(), y, b.getZ()), new Vec3(b.getX() + 1, y, b.getZ() + 1), Colors.UNREACHABLE, 3.0F).setAlwaysOnTop();
			Gizmos.line(new Vec3(b.getX() + 1, y, b.getZ()), new Vec3(b.getX(), y, b.getZ() + 1), Colors.UNREACHABLE, 3.0F).setAlwaysOnTop();
		}
		if (e.aim() != null) {
			Gizmos.line(pos, e.aim(), Colors.AIM, 1.0F).setAlwaysOnTop();
			Gizmos.point(e.aim(), Colors.AIM, 4.0F).setAlwaysOnTop();
		}
		if (e.leader() >= 0) {
			Entity leader = level.getEntity(e.leader());
			if (leader != null) {
				Gizmos.line(pos, centre(leader), Colors.LEADER, 1.0F).setAlwaysOnTop();
			}
		}
		if (e.perch() != null) {
			Gizmos.cuboid(e.perch(), GizmoStyle.stroke(Colors.PERCH, 1.5F)).setAlwaysOnTop();
		}
		label(bird, e, kind, status, target);
	}

	private static void label(final Entity bird, final BirdPathDebugPayload.Entry e, final IntentKind kind, final IntentStatus status,
		final Vec3 target) {
		FlightMode mode = mode(e);
		String line0 = String.format(Locale.ROOT, "%s  %.1f m/s  stamina %d%%", mode, e.speed() * 20, Math.round(e.stamina() * 100));
		String line1;
		if (kind == IntentKind.NONE) {
			line1 = "no intent";
		} else {
			StringBuilder sb = new StringBuilder(kind.name());
			if (status != IntentStatus.ACTIVE) {
				sb.append(' ').append(status);
			}
			if (e.landPhase() >= 0) {
				sb.append(' ').append(enumAt(LandPhase.values(), e.landPhase(), LandPhase.APPROACH));
			}
			sb.append("  ").append(enumAt(Urgency.values(), e.urgency(), Urgency.NORMAL));
			if (kind != IntentKind.STEER) {
				sb.append(String.format(Locale.ROOT, "  %.1f m", bird.position().distanceTo(target)));
			}
			if (e.goArounds() > 0) {
				sb.append("  go-around ").append(e.goArounds());
			}
			line1 = sb.toString();
		}
		String line2 = "by " + e.owner() + (e.goals().isEmpty() ? "" : "  |  " + e.goals());
		double y = bird.getY() + bird.getBbHeight() + 0.45;
		text(line2, bird, y + 0.5, Colors.GOALS);
		text(line1, bird, y + 0.25, kind == IntentKind.NONE ? Colors.GOALS : Colors.TEXT);
		text(line0, bird, y, modeColor(mode));
	}

	private static void text(final String s, final Entity bird, final double y, final int color) {
		Gizmos.billboardText(s, new Vec3(bird.getX(), y, bird.getZ()), TextGizmo.Style.forColorAndCentered(color).withScale(0.32F))
			.setAlwaysOnTop();
	}

	private static void marker(final Vec3 at, final double r, final int color) {
		Gizmos.cuboid(new AABB(at.x - r, at.y - r, at.z - r, at.x + r, at.y + r, at.z + r), GizmoStyle.stroke(color, 2.0F)).setAlwaysOnTop();
	}

	private static Vec3 centre(final Entity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	private static FlightMode mode(final BirdPathDebugPayload.Entry e) {
		return enumAt(FlightMode.values(), e.mode(), FlightMode.GROUNDED);
	}

	private static <T> T enumAt(final T[] values, final int i, final T fallback) {
		return i >= 0 && i < values.length ? values[i] : fallback;
	}

	/** Trail and label colour of a flight mode. */
	public static int modeColor(final FlightMode mode) {
		return switch (mode) {
			case GROUNDED -> 0xFFA0A0A0;
			case TAKEOFF -> 0xFFFF9020;
			case FLAP -> 0xFFFFE040;
			case GLIDE -> 0xFF40C8FF;
			case SOAR -> 0xFF40E060;
			case DIVE -> 0xFFE040E0;
			case HOVER -> 0xFFFF80C0;
			case FLUTTER -> 0xFFFFC080;
			case FLARE -> 0xFFFF4040;
			case SETTLE -> 0xFFB01818;
			case STALL -> 0xFF9050FF;
			case STUMBLE -> 0xFF606060;
			case PASSIVE -> 0xFFFFFFFF;
			case SWIM -> 0xFF3050FF;
			case PLUNGE -> 0xFF00C0FF;
		};
	}

	static final class Colors {
		static final int FLY_TO = 0xFFFFFFFF;
		static final int LAND = 0xFFFF5030;
		static final int GATE = 0xFFFFA030;
		static final int LANE = 0xFFFF7050;
		static final int WALK = 0xFFC08040;
		static final int ORBIT = 0xFF50FF80;
		static final int HOLD = 0xFFC0A0FF;
		static final int STEER = 0xFF40FFFF;
		static final int AIM = 0xB0FFFFFF;
		static final int LEADER = 0x9080FF80;
		static final int PERCH = 0xFFFFE060;
		static final int UNREACHABLE = 0xFFFF2020;
		static final int TEXT = 0xFFFFFFFF;
		static final int GOALS = 0xFFB0B0B0;

		static int dim(final int argb) {
			return (argb & 0x00FFFFFF) | 0x70000000;
		}

		private Colors() {
		}
	}
}
