package org.tzi.use.tla.api;

import java.util.Map;

/** One state of a trace: each variable name the checker prints, with its value as the checker prints it. */
public record State(Map<String, String> values) {
	public State {
		values = Map.copyOf(values);
	}
}
