package com.example.fabulousbirds.test;

import com.example.fabulousbirds.FabulousBirdsConfig;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

/** The short config file: settings carried over from an old long file, nothing but the short settings written, values kept in range. */
public class ConfigGameTest {
	/** A version 3 file (every tuning value, switches under "behaviours"): what is still in the file carries over. */
	@GameTest
	public void oldConfigCarriesOver(final GameTestHelper helper) {
		FabulousBirdsConfig.Data d = FabulousBirdsConfig.parse("""
			{
			  "config_version": 3,
			  "enabled": false,
			  "behaviours": {"perching": false, "startle_on_player": false, "quiet_nights": false, "seed_eating": true,
			    "active_shoulder_landing": false, "sky_flocks": false},
			  "flight": {"gravity": 0.07},
			  "sky_flocks": {"chance_per_minute": 0.2, "max_per_player": 1},
			  "seagulls": {"fishing": false, "steal_food": false, "steal_cooldown": 2400, "max_fish_depth": 2},
			  "client": {"visuals": false, "render_distance": 200}
			}
			""");
		helper.assertTrue(!d.enabled, "enabled");
		helper.assertTrue(!d.allBirds.shyOfPlayers, "startle_on_player -> shy_of_players");
		helper.assertTrue(!d.allBirds.quietNights, "quiet_nights");
		helper.assertTrue(d.allBirds.seedEating, "seed_eating");
		helper.assertTrue(!d.parrots.shoulderLanding, "active_shoulder_landing -> shoulder_landing");
		helper.assertTrue(!d.songbirds.skyFlocks, "sky_flocks switch");
		helper.assertTrue(d.songbirds.skyFlockChancePerMinute == 0.2, "chance_per_minute: " + d.songbirds.skyFlockChancePerMinute);
		helper.assertTrue(d.songbirds.skyFlocksMax == 1, "max_per_player: " + d.songbirds.skyFlocksMax);
		helper.assertTrue(!d.seagulls.fishing && !d.seagulls.stealFood, "seagull switches");
		helper.assertTrue(d.seagulls.stealCooldownMinutes == 2, "steal_cooldown ticks -> minutes: " + d.seagulls.stealCooldownMinutes);
		helper.assertTrue(d.client.renderDistance == 200, "render_distance");
		// Tuning from the old file is dropped: fixed at the defaults.
		FabulousBirdsConfig.Data def = new FabulousBirdsConfig.Data();
		helper.assertTrue(d.behaviours.perching && d.flight.gravity == def.flight.gravity && d.client.visuals
			&& d.seagulls.maxFishDepth == def.seagulls.maxFishDepth, "old tuning values must not be read");

		String json = FabulousBirdsConfig.toJson(d);
		for (String gone : new String[] {"behaviours", "flight", "flocking", "perching", "routine", "soaring", "sky_flights",
			"\"seeds\"", "performance", "network", "debug", "visuals", "max_fish_depth", "steal_range", "\"sky_flocks\": {"}) {
			helper.assertTrue(!json.contains(gone), "written file still has " + gone + ":\n" + json);
		}
		helper.assertTrue(json.contains("\"config_version\": 4") && json.contains("\"shy_of_players\": false")
			&& json.contains("\"sky_flocks_max\": 1") && json.contains("\"spawn_weight\": 6"), "written file:\n" + json);
		// Read back: the same.
		FabulousBirdsConfig.Data again = FabulousBirdsConfig.parse(json);
		helper.assertTrue(FabulousBirdsConfig.toJson(again).equals(json), "reading the written file back changed it");
		helper.succeed();
	}

	/** Out-of-range values are pulled back into range; missing sections get their defaults. */
	@GameTest
	public void configValuesAreKeptInRange(final GameTestHelper helper) {
		FabulousBirdsConfig.Data d = FabulousBirdsConfig.parse("""
			{"config_version": 4, "songbirds": {"spawn_weight": -5, "group_size_min": 5, "group_size_max": 2, "sky_flocks_max": 0},
			 "seagulls": {"steal_cooldown_minutes": 999}}
			""");
		helper.assertTrue(d.songbirds.spawnWeight == 0, "weight -5 -> 0: " + d.songbirds.spawnWeight);
		helper.assertTrue(d.songbirds.groupSizeMin == 5 && d.songbirds.groupSizeMax == 5, "max below min -> min");
		helper.assertTrue(d.songbirds.skyFlocksMax == 1, "sky_flocks_max 0 -> 1");
		helper.assertTrue(d.seagulls.stealCooldownMinutes == 60, "cooldown 999 -> 60 minutes");
		helper.assertTrue(d.parrots != null && d.allBirds != null && d.client.renderDistance == 128, "missing sections -> defaults");
		helper.succeed();
	}
}
