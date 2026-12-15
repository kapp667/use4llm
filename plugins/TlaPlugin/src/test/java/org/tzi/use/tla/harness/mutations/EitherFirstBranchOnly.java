package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ChoiceChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim n-2: an either takes its first branch only, so the second worker never finds its await true. */
public final class EitherFirstBranchOnly {
	public static final Mutation MUTATION = ChoiceChanges.eitherFirstBranchOnly();

	private EitherFirstBranchOnly() {
	}
}
