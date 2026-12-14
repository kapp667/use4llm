package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-39: the plugin does not refuse a while that holds an await and has no label. */
public final class DisableUnlabelledWhileAwait {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.UNLABELLED_WHILE_AWAIT);

	private DisableUnlabelledWhileAwait() {
	}
}
