package org.tzi.use.tla.api;

/**
 * The USE adapter's output and the core's input. model and settings: the kept elements only. slice: the status of
 * every element of the full model. An operation that no kept element reaches is Omitted(NOT_RUN) in slice.
 */
public record LoweredModel(Ir.Model model, Settings settings, Slice slice) {
}
