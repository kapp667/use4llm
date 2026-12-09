package org.tzi.use.tla.api;

/** The checker explores only the steps whose after-state satisfies the Boolean query (ACTION_CONSTRAINT). */
public record ActionConstraint(OpRef query) implements StateReduction {
}
