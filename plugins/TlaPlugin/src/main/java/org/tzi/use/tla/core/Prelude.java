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
				UsePow(a, b) == IF b < 0 THEN Assert(FALSE, "pow() with a negative exponent is not supported.") ELSE IF b = 0 THEN 1 ELSE a ^ b
				UseSubSeq(s, lo, hi) == IF 1 <= lo /\\ lo <= hi /\\ hi <= Len(s) THEN SubSeq(s, lo, hi) ELSE Undef
				SortByKeys(s, k) == LET ps == SortSeq([i \\in DOMAIN s |-> <<k[i], i>>], LAMBDA x, y : x[1] < y[1] \\/ (x[1] = y[1] /\\ x[2] < y[2])) IN [j \\in DOMAIN ps |-> s[ps[j][2]]]
				MapGet(m, k) == IF k \\in DOMAIN m THEN m[k] ELSE Undef
				BagOf(s) == [x \\in {s[i] : i \\in DOMAIN s} |-> Cardinality({i \\in DOMAIN s : s[i] = x})]
				BagCount(b, x) == IF x \\in DOMAIN b THEN b[x] ELSE 0
				BagSize(b) == Cardinality(UNION {{<<x, i>> : i \\in 1..b[x]} : x \\in DOMAIN b})
				BagUnion(a, b) == [x \\in DOMAIN a \\cup DOMAIN b |-> BagCount(a, x) + BagCount(b, x)]
				PowersetGuard(S) == IF Cardinality(S) > 16 THEN Assert(FALSE, "powerset() of a set with " \\o ToString(Cardinality(S)) \\o " elements would have 2^" \\o ToString(Cardinality(S)) \\o " elements; the limit is 16 elements.") ELSE SUBSET S
				FunsOver(s, t) == s > 0 /\\ t > 1 /\\ (s > 16 \\/ t > <<65536, 256, 40, 16, 9, 6, 4, 4, 3, 3, 2, 2, 2, 2, 2, 2>>[s])
				FunctionsGuard(S, T) == IF Undef \\in S \\/ Undef \\in T THEN Undef ELSE IF FunsOver(Cardinality(S), Cardinality(T)) THEN Assert(FALSE, "functions() from a set with " \\o ToString(Cardinality(S)) \\o " elements to a set with " \\o ToString(Cardinality(T)) \\o " elements would have " \\o ToString(Cardinality(T)) \\o "^" \\o ToString(Cardinality(S)) \\o " elements; the limit is 65536 elements.") ELSE [S -> T]
				""";
	}
}
