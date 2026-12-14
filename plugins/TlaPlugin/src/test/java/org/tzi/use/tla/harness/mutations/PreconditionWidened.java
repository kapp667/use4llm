package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ClaimModels;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;
import org.tzi.use.tla.harness.StepRun;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;

/** Claim b-32: the precondition of inc in e1-counter-three.use allows the counter to reach 3, so isThree holds. */
public final class PreconditionWidened {
	public static final Mutation MUTATION = new ProgramChange(program -> StepRun.planOf(ClaimModels.lowered(
			ClaimModels.edit("PreconditionWidened", Env.resource("models/e1-counter-three.use"), "pre below: self.n < 2", "pre below: self.n < 3"),
			new NoConstants())));

	private PreconditionWidened() {
	}
}
