package org.tzi.use.tla.api;

/** A refusal that names one element of the model. */
public record OnElement(ElementRef element, Refusal refusal) implements LoweringRefusal {
}
