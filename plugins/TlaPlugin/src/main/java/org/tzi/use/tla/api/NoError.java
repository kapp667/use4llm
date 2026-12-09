package org.tzi.use.tla.api;

import java.util.Optional;

public record NoError(long distinct, long generated, Optional<StateGraph> graph) implements TlcVerdict {
}
