package org.tzi.use.tla.harness.mutations;

import java.util.Map;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.RecordEdit;

/** Claim b-30: the plan's fairness map is empty, so Spec carries no WF or SF conjunct. */
public final class FairnessDropped {
	public static final Mutation MUTATION = new ProgramChange(program -> RecordEdit.with(program, "plan",
			plan -> RecordEdit.with((Record) plan, "fairness", fairness -> Map.of())));

	private FairnessDropped() {
	}
}
