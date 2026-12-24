package org.tzi.use.tla.api;

/** The element is not in the spec, and leaving it out removes no behavior. */
public record Omitted(OmitReason reason) implements ElementStatus {
}
