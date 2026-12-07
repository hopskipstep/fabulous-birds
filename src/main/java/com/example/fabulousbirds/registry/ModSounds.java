package com.example.fabulousbirds.registry;

import com.example.fabulousbirds.FabulousBirds;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

/** Songbird and seagull sounds (synthesised by small scripts). */
public final class ModSounds {
	public static final SoundEvent SONGBIRD_SONG = register("entity.songbird.song");
	public static final SoundEvent SONGBIRD_CHIRP = register("entity.songbird.chirp");
	public static final SoundEvent SONGBIRD_ALARM = register("entity.songbird.alarm");
	public static final SoundEvent SONGBIRD_HURT = register("entity.songbird.hurt");
	public static final SoundEvent SONGBIRD_DEATH = register("entity.songbird.death");
	public static final SoundEvent SONGBIRD_FLAP = register("entity.songbird.flap");
	public static final SoundEvent SEAGULL_CALL = register("entity.seagull.call");
	public static final SoundEvent SEAGULL_LAUGH = register("entity.seagull.laugh");
	public static final SoundEvent SEAGULL_TRILL = register("entity.seagull.trill");
	public static final SoundEvent SEAGULL_HURT = register("entity.seagull.hurt");
	public static final SoundEvent SEAGULL_DEATH = register("entity.seagull.death");
	public static final SoundEvent SEAGULL_FLAP = register("entity.seagull.flap");

	private ModSounds() {
	}

	private static SoundEvent register(final String path) {
		var id = FabulousBirds.id(path);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	public static void init() {
	}
}
