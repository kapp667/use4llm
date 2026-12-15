package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-2: exists over an empty set is true. */
public final class EmptyExistsTrue {
	public static final Mutation MUTATION = ExprChanges.emptyExistsTrue();

	private EmptyExistsTrue() {
	}
}
