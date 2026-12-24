package org.tzi.use.tla.api;

/** A model invariant. The core's Safety.InvariantRef names a cfg invariant. */
public record InvariantName(ClassRef context, String name) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.INVARIANT;
	}

	@Override
	public String toString() {
		return context.name() + "::" + name;
	}
}
