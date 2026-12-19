package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-21: the plugin does not refuse a Real attribute. */
public final class DisableRealType {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.REAL_TYPE);

	private DisableRealType() {
	}
}
