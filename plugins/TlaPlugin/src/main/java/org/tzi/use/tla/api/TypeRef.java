package org.tzi.use.tla.api;

/** An enum, a data type or a signal declared by the model. */
public record TypeRef(String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.TYPE;
	}

	@Override
	public String toString() {
		return name;
	}
}
