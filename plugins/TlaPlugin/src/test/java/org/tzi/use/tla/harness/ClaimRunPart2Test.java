package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;

/** Part 2 of the claim run of {@link ClaimRunPart}. */
class ClaimRunPart2Test {
	@Test
	void everyLiveClaimOfThePartHoldsAndItsMutantDies() {
		ClaimRunPart.check(2);
	}
}
