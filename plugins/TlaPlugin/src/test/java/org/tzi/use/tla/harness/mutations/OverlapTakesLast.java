package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-1: Nested if with overlapping guards takes the last arm. */
public final class OverlapTakesLast {
	public static final Mutation MUTATION = ExprChanges.overlapTakesLast();

	private OverlapTakesLast() {
	}
}
