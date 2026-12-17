package org.tzi.use.tla.read;

import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MClassInvariant;
import org.tzi.use.uml.mm.MOperation;

/** The annotated element that a key sits on. The unused parts are null: a model has no class, a class has no operation. */
record Target(Kind kind, String element, MClass cls, MOperation op, MClassInvariant invariant) {
	/**
	 * The kinds of element that carry @tla keys. A query is an operation with a result type. No key row accepts the
	 * kinds after INVARIANT, so every key on them is refused by name (#238).
	 */
	enum Kind {
		MODEL("the model"), CLASS("a class"), OPERATION("an operation without result"), QUERY("a query"),
		INVARIANT("an invariant"), ATTRIBUTE("an attribute"), PRECONDITION("a precondition"), POSTCONDITION("a postcondition"),
		ASSOCIATION("an association"), ASSOCIATION_END("an association end"), ENUMERATION("an enumeration");

		private final String text;

		Kind(String text) {
			this.text = text;
		}

		String text() {
			return text;
		}
	}
}
