package org.tzi.use.tla.api;

import java.util.List;
import java.util.Optional;

/**
 * The text of a spec, before SpecWriter writes it. atomic is present exactly when the plan holds Refines. actions are
 * the names of the actions that Next joins, in its order, and are empty when Next is FALSE.
 */
public record GeneratedSpec(Module main, Optional<Module> atomic, String cfg, List<String> actions) {
	public GeneratedSpec {
		actions = List.copyOf(actions);
	}
}
