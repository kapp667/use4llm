package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcessChanges;

/** Claim b-18: the Spec formula carries no weak fairness of the processes. */
public final class ProcessFairnessDropped {
	public static final Mutation MUTATION = ProcessChanges.fairnessDropped();

	private ProcessFairnessDropped() {
	}
}
