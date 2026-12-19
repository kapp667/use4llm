package org.tzi.use.tla.api;

import java.util.List;
import java.util.Optional;

/**
 * A stage that refused. It holds every refusal the stage found, never a partial value. slice: the status of every
 * element, present only when the Slicer refused an empty slice after it decided every status.
 */
public record Refused<T>(NonEmptyList<Refusal> refusals, Optional<Slice> slice) implements Outcome<T> {
	public Refused(NonEmptyList<Refusal> refusals) {
		this(refusals, Optional.empty());
	}

	public static <T> Refused<T> of(Refusal first, Refusal... more) {
		return new Refused<>(new NonEmptyList<>(first, List.of(more)));
	}
}
