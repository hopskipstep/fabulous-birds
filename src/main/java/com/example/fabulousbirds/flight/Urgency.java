package com.example.fabulousbirds.flight;

/** How hurried a flight is; picks cruise speed, bank limit and whether burst flapping is allowed. */
public enum Urgency {
	CALM,
	NORMAL,
	URGENT,
	PANIC;

	public boolean hurried() {
		return this == URGENT || this == PANIC;
	}
}
