package org.tzi.use.tla.api;

/** What the model checker found. Every variant but NoError is refused by Reporter. */
public sealed interface TlcVerdict permits NoError, InvariantViolated, PropertyViolated, Deadlock,
		AssumptionFalse, EvaluationError {
}
