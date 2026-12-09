package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.harness.ClaimModels;

/** Claim b-4: ConstRef K in Listed becomes the empty set. */
public final class ConstRefEmptied {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(ClaimModels.edit("ConstRefEmptied", ClaimModels.handoverText("b/probe-constants.use"), "K->includes(self.n)", "Set{}->includes(self.n)"), org.tzi.use.tla.support.Steps.constProbe(4, 1, 2))));

	private ConstRefEmptied() {
	}
}
