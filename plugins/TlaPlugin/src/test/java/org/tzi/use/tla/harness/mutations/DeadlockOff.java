package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.core.Safety;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.RecordEdit;

/** Claim b-23: the plan's safety no longer asks TLC to check for a deadlock. */
public final class DeadlockOff {
	public static final Mutation MUTATION = new ProgramChange(program -> RecordEdit.with(program, "plan",
			plan -> RecordEdit.with((Record) plan, "safety", safety -> new Safety(((Safety) safety).invariants(), false))));

	private DeadlockOff() {
	}
}
