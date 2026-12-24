package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcessChanges;

/** Claim b-51: the step Acq of a locked process runs without its await. */
public final class AwaitDropped {
	public static final Mutation MUTATION = ProcessChanges.awaitDropped();

	private AwaitDropped() {
	}
}
