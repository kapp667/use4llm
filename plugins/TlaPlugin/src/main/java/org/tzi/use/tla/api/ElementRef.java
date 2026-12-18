package org.tzi.use.tla.api;

/** toString prints the element as the verdict file names it. */
public sealed interface ElementRef permits TypeRef, ClassRef, Ir.AttrRef, AssocRef, OpRef, InvariantName, PostconditionRef, ConstantRef,
		InitStatementRef {
	ElementKind kind();
}
