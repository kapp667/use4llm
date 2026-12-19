package org.tzi.use.tla.api;

/** An operation of a class of the USE model. */
public record OpRef(ClassRef cls, String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.OPERATION;
	}

	@Override
	public String toString() {
		return cls.name() + "::" + name;
	}
}
