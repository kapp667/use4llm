package org.tzi.use.tla.read.slice;

import java.util.Set;
import org.tzi.use.tla.api.AssocRef;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.TypeRef;

/** The elements that one lowered element reads or writes. ops: called operations and queries, and the processes that EnabledOf names. */
record Refs(Set<TypeRef> types, Set<ClassRef> classes, Set<Ir.AttrRef> attrs, Set<AssocRef> assocs, Set<OpRef> ops, Set<String> locals) {
	Refs {
		types = Set.copyOf(types);
		classes = Set.copyOf(classes);
		attrs = Set.copyOf(attrs);
		assocs = Set.copyOf(assocs);
		ops = Set.copyOf(ops);
		locals = Set.copyOf(locals);
	}
}
