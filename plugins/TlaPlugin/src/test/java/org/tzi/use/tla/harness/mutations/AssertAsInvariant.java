package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-34: the assert becomes an invariant on every state. */
public final class AssertAsInvariant {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.assertAsInvariant()));

	private AssertAsInvariant() {
	}
}
