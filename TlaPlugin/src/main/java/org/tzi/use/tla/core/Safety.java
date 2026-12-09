package org.tzi.use.tla.core;

import java.util.List;

/** The invariants that TLC checks, in cfg order, and whether it looks for a deadlock. */
public record Safety(List<InvariantRef> invariants, boolean checkDeadlock) {
	public Safety {
		invariants = List.copyOf(invariants);
	}

	/** An invariant of the module, by name: a USE invariant or a multiplicity check. */
	public record InvariantRef(String name) {
	}
}
