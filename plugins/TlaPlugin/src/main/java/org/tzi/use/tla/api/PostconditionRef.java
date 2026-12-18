package org.tzi.use.tla.api;

/** A postcondition of an operation. */
public record PostconditionRef(OpRef op, String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.POSTCONDITION;
	}

	@Override
	public String toString() {
		return op + "::" + name;
	}
}
