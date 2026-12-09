package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-14: the assigned value becomes 0. */
public final class ValueZero {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.copy("zero")));

	private ValueZero() {
	}
}
