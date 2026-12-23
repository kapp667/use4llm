package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;

/**
 * The verdict where a value is undefined and where an end subsets others is the one of USE's own check of the same state.
 */
class UndefinedAndSubsetsTest {
	@Test
	void aForAllOverANavigationFromAnUndefinedObjectIsViolated() {
		ClaimScript.withExitCode("navigation/nav-forall-of-undefined").assertViolated(0, "Lost");
	}

	@Test
	void aNegatedQuantifierOverAnUndefinedRangeIsViolated() {
		ClaimScript.of("enabled/enabled-not-exists-of-undefined").assertViolated(0, "Lost");
		ClaimScript.of("enabled/enabled-not-forall-of-undefined").assertViolated(0, "Lost");
	}

	@Test
	void aBrokenSubsetsIsReportedBeforeABrokenInvariantOfTheSameState() {
		ClaimScript.of("subsets/subsets-and-invariant").assertViolated(1, "Lead_leads_subsets", "OneLead");
	}

	@Test
	void anEndThatSubsetsTwoEndsIsCheckedAgainstEachOfThem() {
		ClaimScript.of("subsets/subsets-two-ends-first-only").assertViolated(0, "Chief_chiefs_subsets");
		ClaimScript.of("subsets/subsets-two-ends-second-only").assertViolated(0, "Chief_chiefs_subsets");
	}

	@Test
	void aSettingsStepTakesTheUndefinedValueForAnEnumerationParameter() {
		ClaimScript.of("enumeration/enum-param-undefined").assertViolated(1, "Known");
	}
}
