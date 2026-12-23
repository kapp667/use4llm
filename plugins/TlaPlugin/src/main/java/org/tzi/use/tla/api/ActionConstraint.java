package org.tzi.use.tla.api;

/** The checker explores only the steps whose after-state satisfies the Boolean query (ACTION_CONSTRAINT). */
public record ActionConstraint(OpRef query) implements StateReduction {
	/** The setting as the model writes it, for a refusal. */
	@Override
	public String toString() {
		return "actionConstraint=\"" + query + "\"";
	}
}
