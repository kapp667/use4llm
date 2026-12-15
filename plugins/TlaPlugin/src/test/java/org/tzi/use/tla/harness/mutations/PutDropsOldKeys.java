package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-15: put drops the old keys. */
public final class PutDropsOldKeys {
	public static final Mutation MUTATION = CollectionChanges.putDropsOldKeys();

	private PutDropsOldKeys() {
	}
}
