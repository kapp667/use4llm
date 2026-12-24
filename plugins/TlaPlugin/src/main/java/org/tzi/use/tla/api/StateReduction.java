package org.tzi.use.tla.api;

/** A reduction of the state space that the model checker applies. */
public sealed interface StateReduction permits View, ActionConstraint, StateConstraint {
}
