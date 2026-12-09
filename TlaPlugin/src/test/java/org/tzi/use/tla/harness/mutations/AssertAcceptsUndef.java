package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-36: an undefined assert condition reads as true. */
public final class AssertAcceptsUndef {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.undefAccepted()));

	private AssertAcceptsUndef() {
	}
}
