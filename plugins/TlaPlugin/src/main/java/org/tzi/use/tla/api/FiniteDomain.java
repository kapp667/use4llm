package org.tzi.use.tla.api;

import java.util.List;

/** A non-empty finite set of values of one basic type. Integers are Integer, strings String, booleans Boolean. */
public record FiniteDomain(BasicType type, List<Object> values) {
	public FiniteDomain {
		if (values.isEmpty()) {
			throw new IllegalArgumentException("a finite domain is not empty");
		}
		values = List.copyOf(values);
	}
}
