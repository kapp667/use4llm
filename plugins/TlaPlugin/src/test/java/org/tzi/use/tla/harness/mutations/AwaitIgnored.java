package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcessChanges;

/** Claim b-52: the step W of a process runs without its await. */
public final class AwaitIgnored {
	public static final Mutation MUTATION = ProcessChanges.awaitDropped();

	private AwaitIgnored() {
	}
}
