package org.tzi.use.tla.api;

/** The checker identifies the states with the same value of the query (VIEW). */
public record View(OpRef query) implements StateReduction {
	/** The setting as the model writes it, for a refusal. */
	@Override
	public String toString() {
		return "view=\"" + query + "\"";
	}
}
