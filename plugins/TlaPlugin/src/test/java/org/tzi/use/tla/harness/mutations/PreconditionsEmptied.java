package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-29: the precondition list of tick is emptied. */
public final class PreconditionsEmptied {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.clock(3, false)));

	private PreconditionsEmptied() {
	}
}
