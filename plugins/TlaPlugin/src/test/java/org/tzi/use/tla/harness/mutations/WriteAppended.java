package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-12: a write of b is appended to op_assign. */
public final class WriteAppended {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.copy("write")));

	private WriteAppended() {
	}
}
