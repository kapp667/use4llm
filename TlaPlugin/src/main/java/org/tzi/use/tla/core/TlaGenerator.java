package org.tzi.use.tla.core;

import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refused;

/** The core's port: a lowered model in, a generated spec out, or the refusals of the whole-model rules. */
public final class TlaGenerator {
	private TlaGenerator() {
	}

	public static Outcome<GeneratedSpec> generate(LoweredModel input) {
		Outcome<Program> planned = CheckPlanner.plan(input, Set.of());
		if (planned instanceof Ok<Program> ok) {
			return new Ok<>(CheckPlanner.emit(ok.value()));
		}
		return new Refused<>(((Refused<Program>) planned).refusals());
	}
}
