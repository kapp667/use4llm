package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcessChanges;

/** Claim b-17: the Spec formula carries the weak fairness that the model does not ask for. */
public final class ProcessFairnessAdded {
	public static final Mutation MUTATION = ProcessChanges.fairnessAdded();

	private ProcessFairnessAdded() {
	}
}
