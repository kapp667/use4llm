package org.tzi.use.tla.api;

/** A refusal of the lowering, on the element that holds the refused construct or on the model. */
public sealed interface LoweringRefusal permits OnElement, OnModel {
	Refusal refusal();
}
