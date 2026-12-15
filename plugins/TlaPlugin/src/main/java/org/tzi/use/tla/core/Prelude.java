package org.tzi.use.tla.core;

/**
 * The operators that every generated module defines: the undefined value's logic, the pool's first free value, and
 * USE's div and mod, which truncate toward zero where TLA+'s \div and % round toward negative infinity.
 */
public enum Prelude {
	STANDARD;

	/** The definitions, one per line, in the order of the module. */
	String text() {
		return """
				FirstFree(pool, alive) == pool[CHOOSE i \\in 1..Len(pool) : (pool[i] \\notin alive) /\\ (\\A j \\in 1..(i - 1) : pool[j] \\in alive)]
				UOr(a, b) == IF (a = TRUE) \\/ (b = TRUE) THEN TRUE ELSE IF (a = FALSE) /\\ (b = FALSE) THEN FALSE ELSE Undef
				UAnd(a, b) == IF (a = FALSE) \\/ (b = FALSE) THEN FALSE ELSE IF (a = TRUE) /\\ (b = TRUE) THEN TRUE ELSE Undef
				UNot(a) == IF a = Undef THEN Undef ELSE ~a
				UXor(a, b) == IF (a = Undef) \\/ (b = Undef) THEN Undef ELSE a # b
				UseDiv(a, b) == IF b = 0 THEN Undef ELSE LET q == (IF a >= 0 THEN a ELSE -a) \\div (IF b > 0 THEN b ELSE -b) IN IF (a >= 0) = (b > 0) THEN q ELSE -q
				UseMod(a, b) == IF b = 0 THEN Undef ELSE a - b * UseDiv(a, b)
				AnyOf(matches, where) == IF matches = {} THEN Undef ELSE IF \\E a, b \\in matches : a # b THEN Assert(FALSE, where) ELSE CHOOSE x \\in matches : TRUE
				""";
	}
}
