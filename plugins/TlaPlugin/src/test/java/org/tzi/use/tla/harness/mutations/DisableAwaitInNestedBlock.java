package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-46: the plugin does not refuse an await inside a nested block. */
public final class DisableAwaitInNestedBlock {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.AWAIT_IN_NESTED_BLOCK);

	private DisableAwaitInNestedBlock() {
	}
}
