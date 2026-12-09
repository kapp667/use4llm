package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-33: init is emptied and a creation step is added per class. */
public final class InitEmptied {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.initEmptied()));

	private InitEmptied() {
	}
}
