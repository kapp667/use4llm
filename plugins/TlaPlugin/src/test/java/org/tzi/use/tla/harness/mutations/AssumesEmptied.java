package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-5: the assumes are emptied. */
public final class AssumesEmptied {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(ClaimModels.edit("AssumesEmptied", ClaimModels.handoverText("b/probe-constants.use"), "assume Positive: N > 0\nassume InRange: K->forAll(k | k <= N)\n", ""), org.tzi.use.tla.support.Steps.constProbe(0))));

	private AssumesEmptied() {
	}
}
