package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-7: An undefined Integer is not undefined. */
public final class UndefIsZero {
	public static final Mutation MUTATION = ExprChanges.undefIsZero();

	private UndefIsZero() {
	}
}
