package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-3: collect drops its body. */
public final class CollectDropsBody {
	public static final Mutation MUTATION = ExprChanges.collectDropsBody();

	private CollectDropsBody() {
	}
}
