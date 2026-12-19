package org.tzi.use.tla.api;

/** A top-level statement of the init operation, counted from 0 across the steps of Ir.Model.init. */
public record InitStatementRef(OpRef init, int index) implements ElementRef {
	@Override
	public ElementKind kind() {
		return ElementKind.INIT_STATEMENT;
	}

	@Override
	public String toString() {
		return "init#" + index;
	}
}
