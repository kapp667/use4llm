package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-15: the plugin lowers a WriteLine to a skip instead of refusing it. */
public final class DisableOutputStatement {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.OUTPUT_STATEMENT);

	private DisableOutputStatement() {
	}
}
