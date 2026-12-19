package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;

/** Part 0 of the claim run of {@link ClaimRunPart}. */
class ClaimRunPart0Test {
	@Test
	void everyLiveClaimOfThePartHoldsAndItsMutantDies() {
		ClaimRunPart.check(0);
	}
}
