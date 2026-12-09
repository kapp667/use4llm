package org.tzi.use.tla.api;

/** A temporal property of the model. Each query is a Boolean query of the model. */
public sealed interface TemporalProperty permits Always, Eventually, InfinitelyOften, LeadsTo {
}
