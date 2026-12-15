package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProcedureChanges;

/** Claim b-55: each procedure runs as one atomic step, so that no process runs inside a procedure. */
public final class ProcedureStepsMerged {
	public static final Mutation MUTATION = ProcedureChanges.procedureStepsMerged();

	private ProcedureStepsMerged() {
	}
}
