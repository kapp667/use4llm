package org.tzi.use.tla.core;

import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.TemporalProperty;

/** One PROPERTY of the cfg. */
public sealed interface PropertyCheck permits PropertyCheck.Temporal, PropertyCheck.Angle {
	/** A temporal property over the Boolean queries of a class. */
	record Temporal(TemporalProperty property) implements PropertyCheck {
	}

	/** []<><<A>>_vars for a settings step marked angle="true": the step changes the state infinitely often. */
	record Angle(OpRef step) implements PropertyCheck {
	}
}
