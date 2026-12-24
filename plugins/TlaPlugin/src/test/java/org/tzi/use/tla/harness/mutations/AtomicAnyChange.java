package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.Mutation;
import org.tzi.use.tla.harness.RefinesChanges;

/** Claim b-9: the atomic module allows every change, so that no step of the concrete spec can violate it. */
public final class AtomicAnyChange {
	public static final Mutation MUTATION = RefinesChanges.atomicAnyChange();

	private AtomicAnyChange() {
	}
}
