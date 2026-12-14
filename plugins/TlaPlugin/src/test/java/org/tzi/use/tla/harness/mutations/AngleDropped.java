package org.tzi.use.tla.harness.mutations;

import java.util.List;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.RecordEdit;

/** Claims b-21 and b-22: the Angle checks leave the plan's property list. */
public final class AngleDropped {
	public static final Mutation MUTATION = new ProgramChange(program -> RecordEdit.with(program, "plan",
			plan -> RecordEdit.with((Record) plan, "properties",
					properties -> ((List<?>) properties).stream().filter(p -> !p.getClass().getSimpleName().equals("Angle")).toList())));

	private AngleDropped() {
	}
}
