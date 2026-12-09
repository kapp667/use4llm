package org.tzi.use.tla.api;

import java.util.List;
import java.util.Map;

/** What the @tla annotations request. A request only: CheckPlanner decides whether the requests fit together. */
public record Settings(ModelSettings model, Map<ClassRef, ClassSettings> classes,
		Map<OpRef, OpRole> ops, Map<String, InvariantSettings> invariants,
		List<TemporalProperty> properties) {
	public Settings {
		classes = Map.copyOf(classes);
		ops = Map.copyOf(ops);
		invariants = Map.copyOf(invariants);
		properties = List.copyOf(properties);
	}
}
