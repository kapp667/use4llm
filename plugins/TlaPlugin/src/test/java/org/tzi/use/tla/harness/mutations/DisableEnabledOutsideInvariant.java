package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-62: the plugin does not refuse oclIsEnabled() outside an invariant. */
public final class DisableEnabledOutsideInvariant {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.ENABLED_OUTSIDE_INVARIANT);

	private DisableEnabledOutsideInvariant() {
	}
}
