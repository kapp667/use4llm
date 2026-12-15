package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ChoiceChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-14: AnyOf gives 0, not Undef, when no element matches. */
public final class AnyOfZero {
	public static final Mutation MUTATION = ChoiceChanges.anyOfZeroForUndef();

	private AnyOfZero() {
	}
}
