package com.example.fabulousbirds.debug;

import com.example.fabulousbirds.FabulousBirdsConfig;
import com.example.fabulousbirds.FabulousBird;
import com.example.fabulousbirds.ai.BirdBrain;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.nio.file.Path;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

/**
 * {@code /fabulousbirds reload | skyflock | debug paths | debug <targets> | probe <targets> <ticks> | particles <on>} (op level 2).
 */
public final class BirdCommands {
	private BirdCommands() {
	}

	public static void register(final CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("fabulousbirds")
			.requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
			.then(Commands.literal("reload").executes(ctx -> {
				FabulousBirdsConfig.load();
				ctx.getSource().sendSuccess(() -> Component.literal("Fabulous Birds config reloaded"), true);
				return 1;
			}))
			.then(Commands.literal("skyflock").executes(ctx -> {
				// A big sky flock somewhere around the caller, ignoring the chance, time and weather (still needs a songbird biome).
				var source = ctx.getSource();
				var birds = com.example.fabulousbirds.world.SkyFlockSpawner.trySpawnNear(source.getLevel(), source.getPosition(),
					source.getLevel().getRandom());
				if (birds.isEmpty()) {
					source.sendFailure(Component.literal("No sky flock: the most allowed around here are already flying (sky_flocks.max_per_player), or no songbird biome nearby"));
					return 0;
				}
				var at = birds.get(0).position();
				source.sendSuccess(() -> Component.literal(String.format(java.util.Locale.ROOT, "Sky flock of %d songbirds (variant %d) at %.0f %.0f %.0f",
					birds.size(), birds.get(0).getVariant(), at.x, at.y, at.z)), true);
				return birds.size();
			}))
			.then(Commands.literal("debug")
				.then(Commands.literal("paths").executes(BirdCommands::paths))
				.then(Commands.argument("targets", EntityArgument.entities()).executes(BirdCommands::debug)))
			.then(Commands.literal("probe").then(Commands.argument("targets", EntityArgument.entities())
				.then(Commands.argument("ticks", IntegerArgument.integer(1, 20 * 60 * 10)).executes(BirdCommands::probe))))
			.then(Commands.literal("particles").then(Commands.argument("on", BooleanArgument.bool()).executes(ctx -> {
				FabulousBirdsConfig.get().debug.particles = BooleanArgument.getBool(ctx, "on");
				ctx.getSource().sendSuccess(() -> Component.literal("Debug particles " + (FabulousBirdsConfig.get().debug.particles ? "on" : "off")), false);
				return 1;
			}))));
	}

	/** Toggles the in-world path overlay for the calling player (needs the mod on the client). */
	private static int paths(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		ServerPlayer player = ctx.getSource().getPlayerOrException();
		if (!PathDebug.canShow(player)) {
			ctx.getSource().sendFailure(Component.literal("The path overlay needs Fabulous Birds on your client"));
			return 0;
		}
		boolean on = PathDebug.toggle(player);
		ctx.getSource().sendSuccess(() -> Component.literal(on
			? "Bird path overlay on (birds within " + (int) PathDebug.RANGE + " blocks); run again to turn it off"
			: "Bird path overlay off"), false);
		return on ? 1 : 0;
	}

	private static int debug(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		int n = 0;
		for (Entity e : EntityArgument.getEntities(ctx, "targets")) {
			if (e instanceof Mob parrot && parrot instanceof FabulousBird fp && fp.fabulousbirds$flight() != null) {
				BirdFlightControl flight = fp.fabulousbirds$flight();
				BirdBrain brain = fp.fabulousbirds$brain();
				String flock = brain.flock == null ? "none" : ("#" + brain.flock.id() + " size " + brain.flock.size()
					+ (brain.flock.leader() == parrot ? " (leader)" : ""));
				String text = String.format("%s: %s | flock=%s perch=%s roost=%s goals=%s", parrot.getStringUUID().substring(0, 8),
					flight.describe(), flock, brain.perch, brain.roostHome, runningGoals(parrot));
				ctx.getSource().sendSuccess(() -> Component.literal(text), false);
				n++;
			}
		}
		return n;
	}

	private static String runningGoals(final Mob parrot) {
		StringBuilder sb = new StringBuilder();
		((com.example.fabulousbirds.mixin.MobAccessor) parrot).fabulousbirds$goalSelector().getAvailableGoals().forEach(g -> {
			if (g.isRunning()) {
				sb.append(g.getGoal().getClass().getSimpleName()).append(' ');
			}
		});
		return sb.toString().trim();
	}

	private static int probe(final CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
		int ticks = IntegerArgument.getInteger(ctx, "ticks");
		Path dir = ctx.getSource().getServer().getServerDirectory().resolve("fabulousbirds-probe");
		int n = 0;
		for (Entity e : EntityArgument.getEntities(ctx, "targets")) {
			if (e instanceof FabulousBird fp && fp.fabulousbirds$flight() != null) {
				Path file = dir.resolve(e.getStringUUID().substring(0, 8) + "-" + e.level().getGameTime() + ".csv");
				fp.fabulousbirds$flight().probe = new TrajectoryProbe(ticks, file);
				n++;
			}
		}
		int count = n;
		ctx.getSource().sendSuccess(() -> Component.literal("Probing " + count + " parrot(s) for " + ticks + " ticks into " + dir), false);
		return n;
	}
}
