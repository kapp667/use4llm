package org.tzi.use.tla.api;

import java.util.List;

public record PropertyViolated(String name, List<State> trace) implements TlcVerdict {
	public PropertyViolated {
		trace = List.copyOf(trace);
	}
}
