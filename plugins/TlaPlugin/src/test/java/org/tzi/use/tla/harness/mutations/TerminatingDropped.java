package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcessChanges;

/** Claim b-24: Next has no stutter for a run whose processes have all ended, so TLC reports a deadlock. */
public final class TerminatingDropped {
	public static final Mutation MUTATION = ProcessChanges.terminatingDropped();

	private TerminatingDropped() {
	}
}
