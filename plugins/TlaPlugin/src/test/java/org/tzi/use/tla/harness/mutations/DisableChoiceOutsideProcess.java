package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.harness.DisableRule;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-41: the plugin does not refuse an either or a with outside a process step. */
public final class DisableChoiceOutsideProcess {
	public static final Mutation MUTATION = new DisableRule(RefusalCode.CHOICE_OUTSIDE_PROCESS);

	private DisableChoiceOutsideProcess() {
	}
}
