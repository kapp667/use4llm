package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-16: get on a missing key gives a value. */
public final class GetMissingDefined {
	public static final Mutation MUTATION = CollectionChanges.getMissingDefined();

	private GetMissingDefined() {
	}
}
