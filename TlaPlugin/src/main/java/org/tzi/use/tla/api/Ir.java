package org.tzi.use.tla.api;

import java.util.List;

/**
 * The plugin-owned snapshot of the model: what the spec means, with no USE object and no text.
 * U1 lowers no construct, so the lists are empty in every model it returns. U3 and later units fill them.
 */
public final class Ir {
	private Ir() {
	}

	/** A model constant, named as in USE. */
	public record Constant(String name) {
	}

	/** The model's name and the lists of its elements. */
	public record Model(String useName, List<Constant> constants) {
		public Model {
			constants = List.copyOf(constants);
		}
	}
}
