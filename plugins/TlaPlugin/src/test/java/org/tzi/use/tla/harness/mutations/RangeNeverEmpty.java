package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.ExprChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-4: A range whose end is below its start is not empty. */
public final class RangeNeverEmpty {
	public static final Mutation MUTATION = ExprChanges.rangeNeverEmpty();

	private RangeNeverEmpty() {
	}
}
