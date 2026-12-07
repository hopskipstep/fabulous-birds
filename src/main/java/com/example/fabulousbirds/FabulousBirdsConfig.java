package com.example.fabulousbirds;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.annotations.SerializedName;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * Hand-rolled Gson config at {@code config/fabulousbirds.json}. {@link #load()} reads it at startup and on
 * {@code /fabulousbirds reload}. Every value is sanitised, so a broken file never produces NaN physics.
 *
 * <p>The file holds only the settings worth changing (spawning, the big features on or off, a few amounts). The
 * many tuning values (flight physics, flocking, perching, routine times ...) are {@code transient} fields: fixed at
 * their defaults, never read from or written to the file, but still in one place for the code and the gametests.
 *
 * <p>{@code enabled} is read when a parrot is constructed and the spawn settings when the mod starts, so those need
 * a restart. Everything else applies live.
 */
public final class FabulousBirdsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String FILE_NAME = "fabulousbirds.json";

	private static Data current = new Data();

	private FabulousBirdsConfig() {
	}

	public static Data get() {
		return current;
	}

	/** Replaces the live config (gametests use this to toggle behaviours). */
	public static void set(final Data data) {
		current = sanitise(data);
	}

	public static void load() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve(FILE_NAME);
		Data data;
		if (Files.exists(path)) {
			try {
				data = parse(Files.readString(path));
			} catch (Exception e) {
				FabulousBirds.LOGGER.warn("Could not read {}, falling back to defaults.", path, e);
				data = sanitise(new Data());
			}
		} else {
			data = sanitise(new Data());
		}
		current = data;
		write(path, current); // writes defaults for new keys too, and drops keys that are gone
	}

	/** Reads a config file's text: migrates an older file, fills in what is missing and sanitises everything. */
	public static Data parse(final String json) {
		JsonElement tree = JsonParser.parseString(json);
		if (!tree.isJsonObject()) {
			return sanitise(new Data());
		}
		JsonObject root = tree.getAsJsonObject();
		Data data = GSON.fromJson(root, Data.class);
		if (data == null) {
			data = new Data();
		}
		if (data.configVersion < 4) {
			migrateFromLong(root, data);
		}
		return sanitise(data);
	}

	/** The file's text for this config (only the settings in the file; the fixed tuning is left out). */
	public static String toJson(final Data data) {
		return GSON.toJson(data);
	}

	/**
	 * Config files up to version 3 had every tuning value in them, with the switches under {@code behaviours}. The
	 * settings that are still in the file take over what the old file said; the rest is dropped.
	 */
	private static void migrateFromLong(final JsonObject root, final Data data) {
		JsonObject behaviours = object(root, "behaviours");
		data.allBirds.shyOfPlayers = bool(behaviours, "startle_on_player", data.allBirds.shyOfPlayers);
		data.allBirds.quietNights = bool(behaviours, "quiet_nights", data.allBirds.quietNights);
		data.allBirds.seedEating = bool(behaviours, "seed_eating", data.allBirds.seedEating);
		data.parrots.shoulderLanding = bool(behaviours, "active_shoulder_landing", data.parrots.shoulderLanding);
		data.songbirds.skyFlocks = bool(behaviours, "sky_flocks", data.songbirds.skyFlocks);
		JsonObject skyFlocks = object(root, "sky_flocks");
		double chance = number(skyFlocks, "chance_per_minute", data.songbirds.skyFlockChancePerMinute);
		if (data.configVersion >= 3 || chance != 0.04) { // 0.04 was the untouched default before version 3
			data.songbirds.skyFlockChancePerMinute = chance;
		}
		data.songbirds.skyFlocksMax = (int) number(skyFlocks, "max_per_player", data.songbirds.skyFlocksMax);
		JsonObject seagulls = object(root, "seagulls");
		if (seagulls != null && seagulls.has("steal_cooldown")) { // was in ticks
			data.seagulls.stealCooldownMinutes = number(seagulls, "steal_cooldown", 6000) / 1200.0;
		}
	}

	private static @Nullable JsonObject object(final JsonObject parent, final String key) {
		JsonElement e = parent.get(key);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	private static boolean bool(final @Nullable JsonObject parent, final String key, final boolean fallback) {
		JsonElement e = parent != null ? parent.get(key) : null;
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() ? e.getAsBoolean() : fallback;
	}

	private static double number(final @Nullable JsonObject parent, final String key, final double fallback) {
		JsonElement e = parent != null ? parent.get(key) : null;
		return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : fallback;
	}

	private static void write(final Path path, final Data data) {
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, toJson(data));
		} catch (IOException e) {
			FabulousBirds.LOGGER.warn("Could not write config to {}", path, e);
		}
	}

	private static double clamp(final double value, final double min, final double max, final double fallback) {
		if (Double.isNaN(value) || Double.isInfinite(value)) {
			return fallback;
		}
		return Math.max(min, Math.min(max, value));
	}

	private static int clamp(final int value, final int min, final int max) {
		return Math.max(min, Math.min(max, value));
	}

	private static Data sanitise(final Data d) {
		Data def = new Data();
		if (d.songbirds == null) d.songbirds = def.songbirds;
		if (d.seagulls == null) d.seagulls = def.seagulls;
		if (d.parrots == null) d.parrots = def.parrots;
		if (d.allBirds == null) d.allBirds = def.allBirds;
		if (d.client == null) d.client = def.client;
		// The fixed tuning is never in the file; a gametest may have replaced it.
		if (d.behaviours == null) d.behaviours = def.behaviours;
		if (d.flight == null) d.flight = def.flight;
		if (d.flocking == null) d.flocking = def.flocking;
		if (d.perching == null) d.perching = def.perching;
		if (d.routine == null) d.routine = def.routine;
		if (d.soaring == null) d.soaring = def.soaring;
		if (d.skyFlights == null) d.skyFlights = def.skyFlights;
		if (d.seeds == null) d.seeds = def.seeds;
		if (d.skyFlocks == null) d.skyFlocks = def.skyFlocks;
		if (d.performance == null) d.performance = def.performance;
		if (d.network == null) d.network = def.network;
		if (d.debug == null) d.debug = def.debug;

		Songbirds b = d.songbirds;
		b.spawnWeight = clamp(b.spawnWeight, 0, 100);
		b.groupSizeMin = clamp(b.groupSizeMin, 1, 16);
		b.groupSizeMax = clamp(b.groupSizeMax, b.groupSizeMin, 16);
		b.skyFlockChancePerMinute = clamp(b.skyFlockChancePerMinute, 0, 1, def.songbirds.skyFlockChancePerMinute);
		b.skyFlocksMax = clamp(b.skyFlocksMax, 1, 8);

		Seagulls g = d.seagulls;
		g.spawnWeight = clamp(g.spawnWeight, 0, 100);
		g.groupSizeMin = clamp(g.groupSizeMin, 1, 16);
		g.groupSizeMax = clamp(g.groupSizeMax, g.groupSizeMin, 16);
		g.stealCooldownMinutes = clamp(g.stealCooldownMinutes, 0, 60, def.seagulls.stealCooldownMinutes);

		d.client.renderDistance = clamp(d.client.renderDistance, 16, 512, def.client.renderDistance);
		d.configVersion = Data.CURRENT_VERSION;
		return d;
	}

	// ---------------------------------------------------------------- on-disk shape

	public static final class Data {
		static final int CURRENT_VERSION = 4;
		/** Which mod version wrote this file (used to carry settings over from older files). */
		@SerializedName("config_version")
		public int configVersion;
		/** Master switch for parrots: off, parrots created after a restart are fully vanilla. */
		public boolean enabled = true;
		public Songbirds songbirds = new Songbirds();
		public Seagulls seagulls = new Seagulls();
		public Parrots parrots = new Parrots();
		@SerializedName("all_birds")
		public AllBirds allBirds = new AllBirds();
		public Client client = new Client();

		// Fixed tuning: transient, so never read from or written to the file.
		public transient Behaviours behaviours = new Behaviours();
		public transient Flight flight = new Flight();
		public transient Flocking flocking = new Flocking();
		public transient Perching perching = new Perching();
		public transient Routine routine = new Routine();
		public transient Soaring soaring = new Soaring();
		public transient SkyFlights skyFlights = new SkyFlights();
		public transient Seeds seeds = new Seeds();
		public transient SkyFlocks skyFlocks = new SkyFlocks();
		public transient Performance performance = new Performance();
		public transient Network network = new Network();
		public transient Debug debug = new Debug();
	}

	/** Songbirds: spawning (read at startup) and the big sky flocks. */
	public static final class Songbirds {
		/** How common songbirds are next to the other ambient mobs (bats have 10); 0: they never spawn. */
		@SerializedName("spawn_weight")
		public int spawnWeight = 12;
		@SerializedName("group_size_min")
		public int groupSizeMin = 3;
		@SerializedName("group_size_max")
		public int groupSizeMax = 6;
		/** Now and then a big flock of one kind appears high in the sky near a player. */
		@SerializedName("sky_flocks")
		public boolean skyFlocks = true;
		/** Chance per player and minute, by day and in songbird biomes. */
		@SerializedName("sky_flock_chance_per_minute")
		public double skyFlockChancePerMinute = 0.08;
		/** At most this many sky flocks around a player (players close together share them). */
		@SerializedName("sky_flocks_max")
		public int skyFlocksMax = 2;
	}

	/** Seagulls: spawning (read at startup), fishing, stealing food, treasure hints. */
	public static final class Seagulls {
		@SerializedName("spawn_weight")
		public int spawnWeight = 6;
		@SerializedName("group_size_min")
		public int groupSizeMin = 1;
		@SerializedName("group_size_max")
		public int groupSizeMax = 3;
		/** Gulls circle over the water and plunge-dive for cod and salmon (entity tag {@code fabulousbirds:seagull_prey}). */
		public boolean fishing = true;
		/** Gulls snatch one item of food from a survival player holding it (not golden apples). */
		@SerializedName("steal_food")
		public boolean stealFood = true;
		/** A gull that stole doesn't steal again for this long. */
		@SerializedName("steal_cooldown_minutes")
		public double stealCooldownMinutes = 5;
		/** A fish dropped by a player for a gull: the gull shows a buried treasure chest nearby, if there is one. */
		@SerializedName("treasure_hints")
		public boolean treasureHints = true;

		/** Fixed: deepest a fish may swim below the surface for a gull to go for it, blocks. */
		public transient int maxFishDepth = 8;
		/** Fixed: after eating, a gull doesn't hunt for this long, ticks (the actual pause is up to 1.7 times it). */
		public transient int mealCooldown = 3600;
		/** Fixed: how far a gull notices food in a player's hand, blocks. */
		public transient int stealRange = 16;
		/** Fixed: how far from the gull a buried treasure chest is looked for, blocks. */
		public transient int treasureRadius = 24;
		/** Fixed: how long a gull pecks at the ground above the treasure, seconds. */
		public transient int peckSeconds = 60;

		public int stealCooldownTicks() {
			return (int) Math.round(this.stealCooldownMinutes * 1200);
		}
	}

	public static final class Parrots {
		/** Tamed parrots fly to their owner's shoulder by themselves now and then. */
		@SerializedName("shoulder_landing")
		public boolean shoulderLanding = true;
	}

	public static final class AllBirds {
		/** Birds fly off from a survival player walking up to them (and warn the rest of the flock). */
		@SerializedName("shy_of_players")
		public boolean shyOfPlayers = true;
		/** No calls, songs, alarm calls, mob imitation or wingbeats at night (hurt and death sounds stay). */
		@SerializedName("quiet_nights")
		public boolean quietNights = true;
		/** Seeds lying on the ground (item tag {@code fabulousbirds:bird_food}) draw birds in to eat them. */
		@SerializedName("seed_eating")
		public boolean seedEating = true;
	}

	/** Fixed: parts of the birds' daily life (always on; gametests may switch one off). */
	public static final class Behaviours {
		public boolean perching = true;
		public boolean flocking = true;
		public boolean routine = true;
		public boolean soaring = true;
		public boolean skyFlights = true;
		public boolean groundForaging = true;
	}

	/** Flight physics, in blocks and ticks (1 b/t = 20 blocks per second). */
	public static final class Flight {
		/** Gravity used by the flight equations (real 9.81 m/s² in tick units). */
		public double gravity = 0.0245;
		@SerializedName("parasitic_drag")
		public double parasiticDrag = 0.0422;
		@SerializedName("induced_drag")
		public double inducedDrag = 0.000099;
		@SerializedName("flap_accel")
		public double flapAccel = 0.0075;
		@SerializedName("burst_multiplier")
		public double burstMultiplier = 3.0;
		@SerializedName("stall_speed")
		public double stallSpeed = 0.11;
		@SerializedName("max_speed")
		public double maxSpeed = 0.7;
		/** Cruise airspeed for CALM, NORMAL, URGENT, PANIC. */
		@SerializedName("cruise_speeds")
		public double[] cruiseSpeeds = {0.20, 0.26, 0.34, 0.40};
		@SerializedName("max_bank_deg")
		public double maxBankDeg = 45;
		@SerializedName("max_bank_urgent_deg")
		public double maxBankUrgentDeg = 60;
		@SerializedName("roll_rate_deg")
		public double rollRateDeg = 12;
		@SerializedName("max_pitch_rate_deg")
		public double maxPitchRateDeg = 6;
		@SerializedName("stamina_flap_cost")
		public double staminaFlapCost = 0.0012;
		@SerializedName("stamina_regen_glide")
		public double staminaRegenGlide = 0.0008;
		@SerializedName("stamina_regen_rest")
		public double staminaRegenRest = 0.004;
		@SerializedName("max_hover_ticks")
		public int maxHoverTicks = 40;
		@SerializedName("thermal_lift")
		public double thermalLift = 0.06;
		/**
		 * Take off toward open space: when the way toward the target is blocked right at the start (leaves overhead,
		 * a wall beside the bird), launch toward the nearest open direction first and turn once clear. Off: launch
		 * straight at the target (the 1.0.0 behaviour).
		 */
		@SerializedName("open_takeoff")
		public boolean openTakeoff = true;
		/**
		 * Don't choose landing spots the bird can't get to: skip spots in a closed pocket of air (inside a canopy, a
		 * closed room), and avoid a spot for a minute after a landing there failed. Off: the 1.0.0 behaviour.
		 */
		@SerializedName("skip_unreachable")
		public boolean skipUnreachable = true;
	}

	public static final class Flocking {
		public double radius = 10;
		public int neighbours = 7;
		public double separation = 1.5;
		@SerializedName("w_separation")
		public double wSeparation = 1.6;
		@SerializedName("w_alignment")
		public double wAlignment = 1.0;
		@SerializedName("w_cohesion")
		public double wCohesion = 0.6;
		@SerializedName("w_goal")
		public double wGoal = 0.8;
		@SerializedName("startle_radius")
		public double startleRadius = 12;
		@SerializedName("startle_ticks_per_block")
		public double startleTicksPerBlock = 1.2;
	}

	public static final class Perching {
		@SerializedName("search_radius")
		public int searchRadius = 12;
		public int samples = 48;
		@SerializedName("perch_tags")
		public List<String> perchTags = new ArrayList<>(List.of("minecraft:leaves", "minecraft:logs", "minecraft:fences", "minecraft:walls"));
		@SerializedName("min_perch_ticks")
		public int minPerchTicks = 200;
		@SerializedName("max_perch_ticks")
		public int maxPerchTicks = 1200;
	}

	/** Times of day in ticks of the dimension's default clock (0 = sunrise). */
	public static final class Routine {
		@SerializedName("dusk_start")
		public int duskStart = 11800;
		@SerializedName("night_start")
		public int nightStart = 13000;
		public int dawn = 23200;
		@SerializedName("roost_radius")
		public int roostRadius = 24;
	}

	public static final class Soaring {
		@SerializedName("chance_per_minute")
		public double chancePerMinute = 0.15;
		@SerializedName("min_altitude")
		public int minAltitude = 8;
		@SerializedName("max_altitude")
		public int maxAltitude = 20;
		@SerializedName("radius_min")
		public double radiusMin = 6;
		@SerializedName("radius_max")
		public double radiusMax = 9;
	}

	/** Songbird flocks now and then fly high, roam a little and come down again. */
	public static final class SkyFlights {
		/** Chance that the window after a rest (perching, foraging, eating) starts a sky flight (leaders only). */
		public double chance = 0.5;
		/** Flight height above the ground, blocks. */
		@SerializedName("min_altitude")
		public int minAltitude = 40;
		@SerializedName("max_altitude")
		public int maxAltitude = 56;
		/** How far from the take-off point the high legs go, blocks. */
		@SerializedName("roam_radius")
		public int roamRadius = 40;
	}

	/**
	 * Rare big songbird flocks (one variant) that appear high in the sky near a player and stay up there,
	 * roaming in wide loops, until they despawn.
	 */
	public static final class SkyFlocks {
		@SerializedName("min_size")
		public int minSize = 16;
		@SerializedName("max_size")
		public int maxSize = 24;
		/** How far from the player (horizontally) the flock appears, blocks. */
		@SerializedName("min_distance")
		public int minDistance = 40;
		@SerializedName("max_distance")
		public int maxDistance = 80;
	}

	/** Seeds lying on the ground (item tag {@code fabulousbirds:bird_food}) draw birds in to eat them. */
	public static final class Seeds {
		/** How far a bird notices seeds, blocks (vertically half that, up to 6 above). */
		@SerializedName("search_radius")
		public int searchRadius = 16;
		/** Seeds one bird eats before it is full. */
		@SerializedName("per_meal")
		public int perMeal = 3;
		/** How long a full bird ignores seeds, ticks. */
		@SerializedName("full_ticks")
		public int fullTicks = 600;
	}

	public static final class Performance {
		/** Birds with no player this close run their sensors and idle behaviours less often. */
		@SerializedName("lod_player_distance")
		public int lodPlayerDistance = 48;
		/** Above this many airborne birds per level, idle birds stay perched instead of taking off. */
		@SerializedName("max_active_flight_birds")
		public int maxActiveFlightBirds = 128;
	}

	public static final class Network {
		/** Send flight-state packets to clients that have the mod (wing and body poses). */
		@SerializedName("send_flight_state")
		public boolean sendFlightState = true;
		/**
		 * Send per-tick positions of flying parrots (vanilla protocol), so every client, including vanilla
		 * ones, draws the real curved path instead of a 3-tick straight-line interpolation.
		 */
		@SerializedName("stepped_position_sync")
		public boolean steppedPositionSync = true;
	}

	public static final class Client {
		/** Fixed: banking, glide pose, flare pose (client side). */
		public transient boolean visuals = true;
		/** Fixed: on servers without the mod: "off", "subtle" (gentle tilt only) or "full". */
		public transient String vanillaServerFallback = "subtle";
		public transient double maxBankDeg = 55;
		public transient double springOmega = 0.4;
		/**
		 * How far away birds are still drawn, in blocks (scaled by the Entity Distance video setting). Vanilla bases
		 * this on the mob's size: about 21 blocks for a songbird and 40 for a parrot, too short for birds in the sky.
		 * The server's tracking range (128 blocks, capped by its view distance) still applies.
		 */
		@SerializedName("render_distance")
		public double renderDistance = 128;
	}

	public static final class Debug {
		/** Vanilla particles at the intent target, lookahead point and claimed perches. */
		public boolean particles = false;
	}
}
