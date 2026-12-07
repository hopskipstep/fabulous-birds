package com.example.fabulousbirds.debug;

import com.example.fabulousbirds.Birds;
import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.flight.BirdFlightControl;
import com.example.fabulousbirds.flight.FlightState;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.world.entity.Mob;

/**
 * Records one parrot's flight tick by tick and writes it as CSV, for tuning
 * ({@code /fabulousbirds probe <targets> <ticks>}, and the gametests).
 */
public final class TrajectoryProbe {
	public static final String HEADER = "tick,x,y,z,vx,vy,vz,speed,heading,gamma,bank,thrust,drag_mul,mode,stamina,intent,tx,ty,tz,on_ground,h_coll,v_coll,owner";

	/** One recorded tick. */
	public record Sample(long tick, double x, double y, double z, double vx, double vy, double vz, double speed, double heading,
		double gamma, double bank, double thrust, double dragMul, String mode, double stamina, String intent, double tx, double ty, double tz, boolean onGround,
		boolean hColl, boolean vColl, String owner) {
		String csv() {
			return String.format(Locale.ROOT, "%d,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.2f,%.2f,%.2f,%.3f,%.2f,%s,%.3f,%s,%.2f,%.2f,%.2f,%b,%b,%b,%s",
				this.tick, this.x, this.y, this.z, this.vx, this.vy, this.vz, this.speed, this.heading, this.gamma, this.bank,
				this.thrust, this.dragMul, this.mode, this.stamina, this.intent, this.tx, this.ty, this.tz, this.onGround, this.hColl, this.vColl, this.owner);
		}
	}

	private final List<Sample> samples = new ArrayList<>();
	private final int maxTicks;
	private final Path file;
	private long lastTick = Long.MIN_VALUE;

	public TrajectoryProbe(final int maxTicks, final Path file) {
		this.maxTicks = maxTicks;
		this.file = file;
	}

	public List<Sample> samples() {
		return this.samples;
	}

	public boolean full() {
		return this.samples.size() >= this.maxTicks;
	}

	public void sample(final BirdFlightControl flight, final Mob bird) {
		long tick = bird.level().getGameTime();
		if (tick == this.lastTick || this.full()) {
			return;
		}
		this.lastTick = tick;
		FlightState s = flight.state;
		this.samples.add(new Sample(tick, bird.getX(), bird.getY(), bird.getZ(), bird.getDeltaMovement().x, bird.getDeltaMovement().y,
			bird.getDeltaMovement().z, s.speed, Math.toDegrees(s.heading), Math.toDegrees(s.gamma), Math.toDegrees(s.bank), s.thrust,
			s.dragMul, flight.mode().name(), s.stamina, flight.intentKind().name(), flight.intentTarget().x, flight.intentTarget().y,
			flight.intentTarget().z, bird.onGround(), bird.horizontalCollision,
			bird.verticalCollision, ownerName(flight.intentOwner())));
		if (this.full()) {
			this.write();
			flight.probe = null;
		}
	}

	private static String ownerName(final Object owner) {
		if (owner == null) {
			return "-";
		}
		if (owner == BirdFlightControl.NAV) return "NAV";
		if (owner == BirdFlightControl.AUTO) return "AUTO";
		if (owner == BirdFlightControl.FOREIGN) return "FOREIGN";
		return owner.getClass().getSimpleName().isEmpty() ? "test" : owner.getClass().getSimpleName();
	}

	public void write() {
		try {
			Files.createDirectories(this.file.getParent());
			try (BufferedWriter w = Files.newBufferedWriter(this.file)) {
				w.write(HEADER);
				w.newLine();
				for (Sample sample : this.samples) {
					w.write(sample.csv());
					w.newLine();
				}
			}
			FabulousBirds.LOGGER.info("Wrote {} flight samples to {}", this.samples.size(), this.file);
		} catch (IOException e) {
			FabulousBirds.LOGGER.warn("Could not write probe file {}", this.file, e);
		}
	}
}
