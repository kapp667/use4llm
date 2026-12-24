package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-12: SUBSET leaves out the empty set. */
public final class PowersetDropsEmpty {
	public static final Mutation MUTATION = CollectionChanges.powersetDropsEmpty();

	private PowersetDropsEmpty() {
	}
}
