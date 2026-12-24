package org.tzi.use.tla.api;

import java.util.Map;

/** The environment may call the operation on any pooled object, as one atomic step. */
public record SettingsStep(Fairness fair, boolean angle, Map<String, FiniteDomain> params) implements OpRole {
	public SettingsStep {
		params = Map.copyOf(params);
	}
}
