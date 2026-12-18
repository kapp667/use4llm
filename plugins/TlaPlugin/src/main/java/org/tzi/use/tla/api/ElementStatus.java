package org.tzi.use.tla.api;

/** The status of one element in a slice. */
public sealed interface ElementStatus permits Translated, Omitted, Removed {
}
