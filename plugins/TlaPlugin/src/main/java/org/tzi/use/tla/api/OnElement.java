package org.tzi.use.tla.api;

public record OnElement(ElementRef element, Refusal refusal) implements LoweringRefusal {
}
