package org.tzi.use.tla.core;

import org.tzi.use.tla.api.Ir;

/** The IR that the whole-model rules passed, with the identifiers they gave to its elements. */
public record CheckedModel(Ir.Model ir, Names names) {
}
