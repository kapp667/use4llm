package org.tzi.use.tla.api;

/** The body of a process operation. Its fairness comes from the model, never from an annotation. */
public record ProcessBody(Fairness fair) implements OpRole {
}
