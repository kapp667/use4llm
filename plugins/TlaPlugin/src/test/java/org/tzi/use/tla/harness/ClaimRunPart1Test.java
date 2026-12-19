package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;

/** Part 1 of the claim run of {@link ClaimRunPart}. */
class ClaimRunPart1Test {
	@Test
	void everyLiveClaimOfThePartHoldsAndItsMutantDies() {
		ClaimRunPart.check(1);
	}
}
