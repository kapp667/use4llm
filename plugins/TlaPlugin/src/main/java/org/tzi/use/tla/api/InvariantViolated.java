package org.tzi.use.tla.api;

import java.util.List;

public record InvariantViolated(String name, List<State> trace) implements TlcVerdict {
	public InvariantViolated {
		trace = List.copyOf(trace);
	}
}
