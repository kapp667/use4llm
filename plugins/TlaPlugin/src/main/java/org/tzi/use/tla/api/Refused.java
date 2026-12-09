package org.tzi.use.tla.api;

import java.util.List;

/** A stage that refused. It holds every refusal the stage found, never a partial value. */
public record Refused<T>(NonEmptyList<Refusal> refusals) implements Outcome<T> {
	public static <T> Refused<T> of(Refusal first, Refusal... more) {
		return new Refused<>(new NonEmptyList<>(first, List.of(more)));
	}
}
