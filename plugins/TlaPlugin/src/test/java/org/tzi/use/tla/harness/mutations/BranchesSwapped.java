package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-13: then and otherwise are swapped. */
public final class BranchesSwapped {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.copy("swap")));

	private BranchesSwapped() {
	}
}
