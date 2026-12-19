package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.RefinesChanges;

/** Claim b-8: the WITH clause of the refinement instance is removed, so that every attribute maps to itself. */
public final class RefinementMapDropped {
	public static final Mutation MUTATION = RefinesChanges.mapDropped();

	private RefinementMapDropped() {
	}
}
