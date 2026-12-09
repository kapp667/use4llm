package org.tzi.use.tla.api;

/** The checker explores only the states that satisfy the Boolean query (CONSTRAINT). */
public record StateConstraint(OpRef query) implements StateReduction {
}
