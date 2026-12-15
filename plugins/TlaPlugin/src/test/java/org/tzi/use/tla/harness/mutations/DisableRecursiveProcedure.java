package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-57: the plugin does not refuse a procedure that can call itself. */
public final class DisableRecursiveProcedure {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.RECURSIVE_PROCEDURE);

	private DisableRecursiveProcedure() {
	}
}
