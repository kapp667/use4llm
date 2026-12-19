package org.tzi.use.tla.api;

/** The property p leads to q. */
public record LeadsTo(OpRef from, OpRef to) implements TemporalProperty {
}
