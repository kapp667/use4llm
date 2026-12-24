package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-19: the function guard does not test for an undefined element. */
public final class FunUndefKept {
	public static final Mutation MUTATION = CollectionChanges.funUndefKept();

	private FunUndefKept() {
	}
}
