package org.tzi.use.tla.api;

/** A refusal that names no element of the model. */
public record OnModel(Refusal refusal) implements LoweringRefusal {
}
