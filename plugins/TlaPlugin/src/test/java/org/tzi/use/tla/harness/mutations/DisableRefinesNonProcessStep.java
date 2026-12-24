package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-11: the plugin does not refuse a settings step, a call record or a creation step under refines atomic. */
public final class DisableRefinesNonProcessStep {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.REFINES_NON_PROCESS_STEP);

	private DisableRefinesNonProcessStep() {
	}
}
