package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-23: the plugin does not refuse sortedBy with a String key. */
public final class DisableSortStringKey {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.SORT_STRING_KEY);

	private DisableSortStringKey() {
	}
}
