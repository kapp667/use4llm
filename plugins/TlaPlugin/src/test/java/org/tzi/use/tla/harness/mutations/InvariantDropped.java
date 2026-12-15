package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-1: The cfg does not name the invariant bounded. */
public final class InvariantDropped {
	public static final Mutation MUTATION = ExprChanges.invariantDropped();

	private InvariantDropped() {
	}
}
