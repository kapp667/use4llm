package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcessChanges;

/** Claim b-50: the goto back to Start writes Done, so the process ends. */
public final class GotoEndsProcess {
	public static final Mutation MUTATION = ProcessChanges.gotoEndsProcess();

	private GotoEndsProcess() {
	}
}
