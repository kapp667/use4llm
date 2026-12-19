package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-58: the plugin does not refuse a labelled operation with a result type called from a process. */
public final class DisableProcedureResult {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.PROCEDURE_RESULT);

	private DisableProcedureResult() {
	}
}
