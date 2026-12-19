package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-22: the plugin does not refuse a bare pow. */
public final class DisableBarePow {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.BARE_POW);

	private DisableBarePow() {
	}
}
