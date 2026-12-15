package org.tzi.use.tla.core;

import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.TemporalProperty;

/** One PROPERTY of the cfg. */
public sealed interface PropertyCheck permits PropertyCheck.Temporal, PropertyCheck.Angle, PropertyCheck.Refines {
	/** A temporal property over the Boolean queries of a class. */
	record Temporal(TemporalProperty property) implements PropertyCheck {
	}

	/** []<><<A>>_vars for a settings step marked angle="true": the step changes the state infinitely often. */
	record Angle(OpRef step) implements PropertyCheck {
	}

	/** Refines == Abs!Spec: every step of the model is a stutter or a step of the atomic reading, under the refinement map. */
	record Refines() implements PropertyCheck {
	}
}
