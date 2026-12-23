package org.tzi.use.tla.api;

import java.util.List;
import java.util.Map;

/**
 * What the @tla annotations request. A request only: CheckPlanner decides whether the requests fit together.
 * otherAnnotations: each annotation of another tool that the parser left alone, as "@name on element".
 */
public record Settings(ModelSettings model, Map<ClassRef, ClassSettings> classes,
		Map<OpRef, OpRole> ops, Map<String, InvariantSettings> invariants,
		List<TemporalProperty> properties, List<String> otherAnnotations) {
	public Settings {
		classes = Map.copyOf(classes);
		ops = Map.copyOf(ops);
		invariants = Map.copyOf(invariants);
		properties = List.copyOf(properties);
		otherAnnotations = List.copyOf(otherAnnotations);
	}

	/** The settings of a model that carries no annotation of another tool. */
	public Settings(ModelSettings model, Map<ClassRef, ClassSettings> classes, Map<OpRef, OpRole> ops, Map<String, InvariantSettings> invariants,
			List<TemporalProperty> properties) {
		this(model, classes, ops, invariants, properties, List.of());
	}
}
