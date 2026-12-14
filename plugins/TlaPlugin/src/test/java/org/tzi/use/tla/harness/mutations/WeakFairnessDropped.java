package org.tzi.use.tla.harness.mutations;

import java.util.function.UnaryOperator;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;

/** Claim b-19: the model text of the claim loses fair="weak", so no call record is weakly fair. The claim edits the text. */
public final class WeakFairnessDropped {
	public static final Mutation MUTATION = new ProgramChange(UnaryOperator.identity());

	private WeakFairnessDropped() {
	}
}
