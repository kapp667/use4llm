package org.tzi.use.tla.api;

import java.util.List;

public record Deadlock(List<State> trace) implements TlcVerdict {
	public Deadlock {
		trace = List.copyOf(trace);
	}
}
