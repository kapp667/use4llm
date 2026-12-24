package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-7: the plugin guesses the values of constants that have none. */
public final class DisableConstantsUnset {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.CONSTANTS_UNSET);

	private DisableConstantsUnset() {
	}
}
