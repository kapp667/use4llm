package org.tzi.use.tla.api;

import java.util.List;
import java.util.Optional;

/**
 * The text of a spec, before SpecWriter writes it. atomic is present exactly when the plan holds Refines. actions are
 * the names of the actions that Next joins, in its order, and are empty when Next is FALSE. sources: the model element
 * that each operator of an action comes from, the class of a creation step or the operation of a call step, records or
 * process set. For a call record set or a process set, these are its _next operator, its disjunction per record or
 * object, and one operator per step. Each edge label that an action marks in TLC's graph, without its arguments, is one
 * of these keys.
 */
public record GeneratedSpec(Module main, Optional<Module> atomic, String cfg, List<String> actions, java.util.Map<String, ElementRef> sources) {
	public GeneratedSpec {
		actions = List.copyOf(actions);
		sources = java.util.Map.copyOf(sources);
	}

	/** A spec whose actions name no model element. */
	public GeneratedSpec(Module main, Optional<Module> atomic, String cfg, List<String> actions) {
		this(main, atomic, cfg, actions, java.util.Map.of());
	}
}
