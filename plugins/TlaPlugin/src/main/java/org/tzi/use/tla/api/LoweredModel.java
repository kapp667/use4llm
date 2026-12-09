package org.tzi.use.tla.api;

/** The USE adapter's output and the core's input. */
public record LoweredModel(Ir.Model model, Settings settings) {
}
