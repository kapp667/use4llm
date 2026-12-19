package org.tzi.use.tla.harness;

/** A typed broken variant of a claim. Its classes sit in this package so that the sealed list holds. */
public sealed interface Mutation permits ProgramChange, SpecChange, DisableRule {
}
