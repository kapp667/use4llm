package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-47: the plugin does not refuse an await that does not open the step of a process. */
public final class DisableAwaitNotFirst {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.AWAIT_NOT_FIRST);

	private DisableAwaitNotFirst() {
	}
}
