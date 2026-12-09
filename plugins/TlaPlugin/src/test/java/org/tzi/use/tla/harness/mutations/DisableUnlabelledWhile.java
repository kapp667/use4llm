package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-16: the plugin lowers an unlabelled while loop instead of refusing it. */
public final class DisableUnlabelledWhile {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.UNLABELLED_WHILE);

	private DisableUnlabelledWhile() {
	}
}
