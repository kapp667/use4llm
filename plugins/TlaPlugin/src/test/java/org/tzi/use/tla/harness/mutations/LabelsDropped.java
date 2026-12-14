package org.tzi.use.tla.harness.mutations;

import java.util.function.UnaryOperator;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;

/** Claim b-20: the model text of the claim loses its label lines, so a transfer runs as one step. The claim edits the text. */
public final class LabelsDropped {
	public static final Mutation MUTATION = new ProgramChange(UnaryOperator.identity());

	private LabelsDropped() {
	}
}
