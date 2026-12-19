package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim n-1: UseDiv is the floor division of TLA+. */
public final class DivFloors {
	public static final Mutation MUTATION = ExprChanges.divFloors();

	private DivFloors() {
	}
}
