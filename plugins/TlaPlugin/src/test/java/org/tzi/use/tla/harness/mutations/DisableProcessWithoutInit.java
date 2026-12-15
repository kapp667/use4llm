package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-54: the plugin does not refuse a process operation in a model with no init operation. */
public final class DisableProcessWithoutInit {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.PROCESS_WITHOUT_INIT);

	private DisableProcessWithoutInit() {
	}
}
