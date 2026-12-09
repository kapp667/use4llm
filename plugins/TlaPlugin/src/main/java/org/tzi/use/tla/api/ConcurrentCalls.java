package org.tzi.use.tla.api;

import java.util.Map;

/** Some call records may run the operation concurrently, step by step. */
public record ConcurrentCalls(int records, boolean reuse, Fairness fair, Map<String, FiniteDomain> params)
		implements OpRole {
	public ConcurrentCalls {
		params = Map.copyOf(params);
	}
}
