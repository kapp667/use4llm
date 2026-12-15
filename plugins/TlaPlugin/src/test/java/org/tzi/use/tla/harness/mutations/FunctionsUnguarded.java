package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-20: the limit test of functions() is always false. */
public final class FunctionsUnguarded {
	public static final Mutation MUTATION = CollectionChanges.functionsUnguarded();

	private FunctionsUnguarded() {
	}
}
