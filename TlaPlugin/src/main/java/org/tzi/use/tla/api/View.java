package org.tzi.use.tla.api;

/** The checker identifies the states with the same value of the query (VIEW). */
public record View(OpRef query) implements StateReduction {
}
