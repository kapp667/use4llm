package org.tzi.use.tla.harness.mutations;

import java.util.function.UnaryOperator;
import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.ProgramChange;

/** Claims b-38 and b-48: the model text of the claim loses the goto that its body ends a path with. The claim edits the text, so this constant only names the variant. */
public final class GotoDropped {
	public static final Mutation MUTATION = new ProgramChange(UnaryOperator.identity());

	private GotoDropped() {
	}
}
