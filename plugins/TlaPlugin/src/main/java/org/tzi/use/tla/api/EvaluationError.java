package org.tzi.use.tla.api;

import java.util.List;

public record EvaluationError(String message, List<State> trace) implements TlcVerdict {
	public EvaluationError {
		trace = List.copyOf(trace);
	}
}
