package org.tzi.use.tla.api;

/** Every lowering refusal that names the element, in lowering order. */
public record RemovedByCode(NonEmptyList<Refusal> causes) implements Removed {
}
