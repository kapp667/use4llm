package org.tzi.use.tla.api;

/** An association of the model. */
public record AssocRef(String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.ASSOCIATION;
	}

	@Override
	public String toString() {
		return name;
	}
}
