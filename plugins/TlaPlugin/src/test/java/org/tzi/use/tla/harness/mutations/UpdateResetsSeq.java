package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-8: The update of n also resets s. */
public final class UpdateResetsSeq {
	public static final Mutation MUTATION = ExprChanges.updateResetsSeq();

	private UpdateResetsSeq() {
	}
}
