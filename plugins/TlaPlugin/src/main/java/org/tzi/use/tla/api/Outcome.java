package org.tzi.use.tla.api;

/** The result of a port: a value, or one or more refusals. A refusal is a value, never an exception. */
public sealed interface Outcome<T> permits Ok, Refused {
}
