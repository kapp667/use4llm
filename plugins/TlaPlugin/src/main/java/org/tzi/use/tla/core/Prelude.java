package org.tzi.use.tla.core;

/** The operators that every generated module defines: the undefined value's logic and the pool's first free value. */
public enum Prelude {
	STANDARD;

	/** The definitions, one per line, in the order of the module. */
	String text() {
		return """
				FirstFree(pool, alive) == pool[CHOOSE i \\in 1..Len(pool) : (pool[i] \\notin alive) /\\ (\\A j \\in 1..(i - 1) : pool[j] \\in alive)]
				UOr(a, b) == IF (a = TRUE) \\/ (b = TRUE) THEN TRUE ELSE IF (a = FALSE) /\\ (b = FALSE) THEN FALSE ELSE Undef
				UAnd(a, b) == IF (a = FALSE) \\/ (b = FALSE) THEN FALSE ELSE IF (a = TRUE) /\\ (b = TRUE) THEN TRUE ELSE Undef
				UNot(a) == IF a = Undef THEN Undef ELSE ~a
				AnyOf(matches, where) == IF matches = {} THEN Undef ELSE IF \\E a, b \\in matches : a # b THEN Assert(FALSE, where) ELSE CHOOSE x \\in matches : TRUE
				""";
	}
}
