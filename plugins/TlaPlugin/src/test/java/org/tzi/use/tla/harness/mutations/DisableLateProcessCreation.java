package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-53: the plugin does not refuse a step that can create an object of a process class. */
public final class DisableLateProcessCreation {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.LATE_PROCESS_CREATION);

	private DisableLateProcessCreation() {
	}
}
