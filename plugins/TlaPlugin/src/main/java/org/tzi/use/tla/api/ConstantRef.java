package org.tzi.use.tla.api;

public record ConstantRef(String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.CONSTANT;
	}

	@Override
	public String toString() {
		return name;
	}
}
