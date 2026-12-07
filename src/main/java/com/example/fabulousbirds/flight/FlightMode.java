package com.example.fabulousbirds.flight;

/** What the bird's body is doing. The client visuals are keyed off this too (see {@code VisualMode}). */
public enum FlightMode {
	/** Standing, walking or perched: vanilla ground physics. */
	GROUNDED,
	/** Leg jump plus burst flapping, steep climb. */
	TAKEOFF,
	/** Powered flight: wings beating. */
	FLAP,
	/** Unpowered: wings spread, trading height for speed. */
	GLIDE,
	/** Circling on rising air. */
	SOAR,
	/** Steep descent with folded wings. */
	DIVE,
	/** Short powered hover (expensive, limited budget). */
	HOVER,
	/** Slow, highly manoeuvrable flapping for tight spaces. */
	FLUTTER,
	/** Landing brake: nose up, wings forward, legs out. */
	FLARE,
	/** Last block of a landing: slow controlled descent onto the spot. */
	SETTLE,
	/** Too slow to fly: nose drops to regain speed. */
	STALL,
	/** Knocked about (hit, pushed): no control for a few ticks. */
	STUMBLE,
	/** Riding, NoAI or flight disabled: vanilla handles everything. */
	PASSIVE,
	/** In water or lava: vanilla fluid physics (swimming birds, see {@code BirdProfile.swims}, float on the surface). */
	SWIM,
	/** Under water after a plunge-dive (gulls fishing): momentum, then wing-swimming, then back up. */
	PLUNGE;

	public boolean airborne() {
		return this != GROUNDED && this != PASSIVE && this != SWIM && this != PLUNGE;
	}

	/** Modes where the controller sets the velocity directly instead of running the aerodynamic model. */
	public boolean direct() {
		return this == HOVER || this == FLUTTER || this == SETTLE;
	}

	/** Wings beating (audible, and the client shows flapping). */
	public boolean flapping() {
		return this == TAKEOFF || this == FLAP || this == HOVER || this == FLUTTER || this == SETTLE;
	}
}
