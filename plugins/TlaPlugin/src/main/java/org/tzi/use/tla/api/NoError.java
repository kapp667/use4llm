package org.tzi.use.tla.api;

import java.util.Optional;

/** A run with no error: TLC's distinct-state count and its initial-state count. */
public record NoError(long distinct, long initial, Optional<StateGraph> graph) implements TlcVerdict {
}
