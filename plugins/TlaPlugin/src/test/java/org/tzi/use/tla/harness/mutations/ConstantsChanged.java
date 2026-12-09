package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-3: constant N holds 2. */
public final class ConstantsChanged {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.constProbe(2, 1, 2)));

	private ConstantsChanged() {
	}
}
