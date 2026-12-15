package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-13: the powerset guard never stops TLC. */
public final class PowersetUnguarded {
	public static final Mutation MUTATION = CollectionChanges.powersetUnguarded();

	private PowersetUnguarded() {
	}
}
