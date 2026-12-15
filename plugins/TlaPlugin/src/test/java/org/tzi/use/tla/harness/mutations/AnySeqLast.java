package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-6: any on a Sequence picks the last match. */
public final class AnySeqLast {
	public static final Mutation MUTATION = ExprChanges.anySeqLast();

	private AnySeqLast() {
	}
}
