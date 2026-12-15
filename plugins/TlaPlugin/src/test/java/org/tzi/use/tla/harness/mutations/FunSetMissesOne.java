package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-18: the function set lacks one map. */
public final class FunSetMissesOne {
	public static final Mutation MUTATION = CollectionChanges.funSetMissesOne();

	private FunSetMissesOne() {
	}
}
