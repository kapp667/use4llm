package org.tzi.use.tla.core;

import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InternalError;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;

/** The test port of the core. Only tests call it, so a production class that calls it breaks rule R4. */
public final class CoreTestPort {
	private CoreTestPort() {
	}

	@SuppressWarnings("DoNotCallSuggester") // a stub of U1: its callers are real, the body lands in a later unit
	public static Outcome<Program> plan(LoweredModel input, Set<RefusalCode> disabled) {
		throw new InternalError("check planning lands in U3");
	}

	@SuppressWarnings("DoNotCallSuggester") // a stub of U1: its callers are real, the body lands in a later unit
	public static Program withModel(Program program, Ir.Model changed) {
		throw new InternalError("check planning lands in U3");
	}

	@SuppressWarnings("DoNotCallSuggester") // a stub of U1: its callers are real, the body lands in a later unit
	public static GeneratedSpec emit(Program program) {
		throw new InternalError("emitting lands in U3");
	}
}
