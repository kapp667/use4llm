package org.tzi.use.tla.api;

import java.util.List;

/** TLC found the temporal or action properties names violated, each name as the cfg states it. */
public record PropertyViolated(List<String> names, List<State> trace) implements TlcVerdict {
	public PropertyViolated {
		if (names.isEmpty()) {
			throw new IllegalArgumentException("a property violation names at least one property");
		}
		names = List.copyOf(names);
		trace = List.copyOf(trace);
	}
}
