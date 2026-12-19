package org.tzi.use.tla.harness.mutations;

import org.tzi.use.tla.harness.CollectionChanges;
import org.tzi.use.tla.harness.Mutation;

/** Claim a-10: the product has its pair swapped. */
public final class ProductSwapped {
	public static final Mutation MUTATION = CollectionChanges.productSwapped();

	private ProductSwapped() {
	}
}
