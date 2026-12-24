package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-2: The query fact has base case 0. */
public final class FactBaseZero {
	public static final Mutation MUTATION = ExprChanges.factBaseZero();

	private FactBaseZero() {
	}
}
