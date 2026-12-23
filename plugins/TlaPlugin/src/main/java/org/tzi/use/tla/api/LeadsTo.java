package org.tzi.use.tla.api;

/** The property p leads to q. */
public record LeadsTo(OpRef from, OpRef to) implements TemporalProperty {
	/** The setting as the model writes it, for a refusal. */
	@Override
	public String toString() {
		return "leadsTo=\"" + to.name() + "\" on " + from;
	}
}
