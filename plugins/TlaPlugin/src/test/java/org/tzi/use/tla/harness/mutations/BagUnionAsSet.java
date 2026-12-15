package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-11: the union of two bags counts like a Set union. */
public final class BagUnionAsSet {
	public static final Mutation MUTATION = CollectionChanges.bagUnionAsSet();

	private BagUnionAsSet() {
	}
}
