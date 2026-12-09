package org.tzi.use.tla.core;

import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InternalError;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;

/** The core's port: a lowered model in, a generated spec out. U1 has no analysis yet, so every call breaks the contract. */
public final class TlaGenerator {
	private TlaGenerator() {
	}

	@SuppressWarnings("DoNotCallSuggester") // a stub of U1: its callers are real, the body lands in a later unit
	public static Outcome<GeneratedSpec> generate(LoweredModel input) {
		throw new InternalError("model analysis lands in U3");
	}
}
