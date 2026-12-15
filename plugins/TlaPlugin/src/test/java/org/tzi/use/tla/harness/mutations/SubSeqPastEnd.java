package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-9: a guard one past the end makes beyondEnd defined. */
public final class SubSeqPastEnd {
	public static final Mutation MUTATION = CollectionChanges.subSeqPastEnd();

	private SubSeqPastEnd() {
	}
}
