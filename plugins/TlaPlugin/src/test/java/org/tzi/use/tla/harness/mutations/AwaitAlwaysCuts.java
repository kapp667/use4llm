package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.AwaitGuard;
import org.tzi.use.tla.harness.Mutation;

/** Claim b-45: the await always ends the step, even where its condition holds. Claim C3 alone kills it, because a projection that ignores the pc sees no difference in b-43 and b-44. */
public final class AwaitAlwaysCuts {
	public static final Mutation MUTATION = AwaitGuard.alwaysCuts();

	private AwaitAlwaysCuts() {
	}
}
