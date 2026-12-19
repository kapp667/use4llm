package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-5: concat has its arguments swapped. */
public final class ConcatSwapped {
	public static final Mutation MUTATION = ExprChanges.concatSwapped();

	private ConcatSwapped() {
	}
}
