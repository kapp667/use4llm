package org.tzi.use.tla.api;

/** The number of model values of a class's pool. At least 1. */
public record PoolSize(int value) {
	public PoolSize {
		if (value < 1) {
			throw new IllegalArgumentException("a pool holds at least one value");
		}
	}
}
