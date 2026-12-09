package org.tzi.use.tla.harness;

import org.tzi.use.tla.api.RefusalCode;

/** What a live claim compares, typed from the predicate column of coverage.tsv. */
public sealed interface ClaimPredicate {
	record VerdictEquals() implements ClaimPredicate {
	}

	record DistinctStatesEqual(int n) implements ClaimPredicate {
	}

	record ReachableValuesEqual(String projection) implements ClaimPredicate {
	}

	record InitialStateEqual() implements ClaimPredicate {
	}

	record ValuesPerStateEqual(String query) implements ClaimPredicate {
	}

	record TraceLengthEqual(int n) implements ClaimPredicate {
	}

	record Refused(RefusalCode code, String element) implements ClaimPredicate {
	}
}
