package org.tzi.use.tla.api;

/** An element of the model that a slice gives a status. toString prints it as the verdict file names it. */
public sealed interface ElementRef permits TypeRef, ClassRef, Ir.AttrRef, AssocRef, OpRef, InvariantName, PostconditionRef, ConstantRef,
		InitStatementRef {
	ElementKind kind();
}
