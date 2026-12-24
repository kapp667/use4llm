package org.tzi.use.tla.api;

/** The name of a class of the USE model. */
public record ClassRef(String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.CLASS;
	}

	@Override
	public String toString() {
		return name;
	}
}
