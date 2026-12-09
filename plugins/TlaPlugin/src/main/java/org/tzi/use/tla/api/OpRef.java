package org.tzi.use.tla.api;

/** An operation of a class of the USE model. */
public record OpRef(ClassRef cls, String name) {
	@Override
	public String toString() {
		return cls.name() + "::" + name;
	}
}
