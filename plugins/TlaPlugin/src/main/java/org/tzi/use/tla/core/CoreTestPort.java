package org.tzi.use.tla.core;

import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;

/** The test port of the core. Only tests call it, so a production class that calls it breaks rule R4. */
public final class CoreTestPort {
	private CoreTestPort() {
	}

	public static Outcome<Program> plan(LoweredModel input, Set<RefusalCode> disabled) {
		return CheckPlanner.plan(input, disabled);
	}

	/** The program with another model, the names and the plan kept. */
	public static Program withModel(Program program, Ir.Model changed) {
		return new Program(new CheckedModel(changed, program.model().names()), program.plan(), program.prelude(), program.slice());
	}

	public static GeneratedSpec emit(Program program) {
		return CheckPlanner.emit(program);
	}
}
