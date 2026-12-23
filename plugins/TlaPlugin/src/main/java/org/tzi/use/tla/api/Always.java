package org.tzi.use.tla.api;

public record Always(OpRef query) implements TemporalProperty {
	/** The setting as the model writes it, for a refusal. */
	@Override
	public String toString() {
		return "property=\"always\" on " + query;
	}
}
