package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-17: the plugin writes for a model that USE did not load. */
public final class DisableNoModel {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.NO_MODEL);

	private DisableNoModel() {
	}
}
