package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.AwaitGuard;
import org.tzi.use.tla.harness.Mutation;

/** Claims b-43 and b-44: the call blocks at an await even where its condition holds. */
public final class AwaitAlwaysBlocks {
	public static final Mutation MUTATION = AwaitGuard.alwaysBlocks();

	private AwaitAlwaysBlocks() {
	}
}
