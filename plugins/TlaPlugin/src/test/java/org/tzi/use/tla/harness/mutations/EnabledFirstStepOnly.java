package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.EnabledChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-60: ENABLED of the process action is replaced by ENABLED of its first step. */
public final class EnabledFirstStepOnly {
	public static final Mutation MUTATION = EnabledChanges.firstStepOnly();

	private EnabledFirstStepOnly() {
	}
}
