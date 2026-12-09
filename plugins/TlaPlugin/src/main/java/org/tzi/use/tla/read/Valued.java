package org.tzi.use.tla.read;

import java.util.Map;
import org.tzi.use.uml.ocl.value.Value;

/** One value per constant that the session holds. Source checks that every constant of the model has one. */
public record Valued(Map<String, Value> values) implements ConstantValues {
	public Valued {
		values = Map.copyOf(values);
	}
}
