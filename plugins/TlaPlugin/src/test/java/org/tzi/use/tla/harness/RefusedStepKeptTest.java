package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What stays as it was beside the report of a refused process step: a guarded statement, a condition that USE takes as
 * false, a call whose precondition holds, a refused call of the environment, which is no transition, and the refusals.
 */
class RefusedStepKeptTest {
	private static final String ENVIRONMENT_ERROR = "Error: The value of expression `self.next' is undefined.";

	private static int states(ClaimScript claim) {
		return ((Number) claim.verdict().get("distinct_states")).intValue();
	}

	/** USE refuses a call of a labelled operation there, and the plugin leaves the process out and covers nothing. */
	private static void assertCallStaysRefused(String model, String call) {
		ClaimScript claim = ClaimScript.of("refused/" + model);
		assertEquals(1, claim.useErrors().size(), claim.run().transcript());
		assertTrue(claim.useErrors().get(0).startsWith("Error: Procedure `W::q' is called from `" + call + "', which no label"),
				claim.run().transcript());
		assertEquals(1, claim.errors().size(), claim.run().transcript());
		assertTrue(claim.errors().get(0).startsWith("Error: tla: ONLY_INITIAL_STATES "), claim.run().transcript());
		claim.assertRemoved("W::run", "code", "UNKNOWN_STATEMENT");
		claim.assertOutcome("refused", 4);
	}

	@Test
	void K1_aStatementUnderAGuardThatItsObjectIsDefinedPasses() {
		ClaimScript.withExitCode("refused/body-guarded").assertPass(2);
	}

	@Test
	void K2_anUndefinedConditionOfIfTakesElse() {
		ClaimScript.of("refused/body-if").assertPass(3);
	}

	@Test
	void K3_aCallWhosePreconditionHoldsPasses() {
		ClaimScript.of("refused/procedure-holds").assertPass(5);
	}

	@Test
	void K4_aSettingsStepWhoseCallUseRefusesIsNoTransition() {
		ClaimScript claim = ClaimScript.of("refused/settings-step");
		assertEquals(List.of(ENVIRONMENT_ERROR), claim.useErrors(), claim.run().transcript());
		claim.assertPartialPass();
		assertEquals(2, states(claim), claim.run().transcript());
		assertEquals(List.of("Worker::other"), claim.verdict().get("never_enabled"), claim.run().transcript());
	}

	@Test
	void K5_aCallRecordWhoseCallUseRefusesIsNoTransition() {
		ClaimScript claim = ClaimScript.of("refused/call-record");
		assertEquals(List.of(ENVIRONMENT_ERROR), claim.useErrors(), claim.run().transcript());
		assertEquals(List.of("Error: tla: DEADLOCK after 2 steps"), claim.errors(), claim.run().transcript());
		claim.assertOutcome("deadlock", 11);
	}

	@Test
	void K6_aFailedAssertOfAProcessStopsTheRun() {
		ClaimScript claim = ClaimScript.of("refused/body-assert");
		assertEquals(List.of("Error: Assertion `self.b' is undefined. The step of Worker1 is undone."), claim.useErrors(), claim.run().transcript());
		claim.assertStops("Worker::run: assertion 'self.b' failed");
	}

	@Test
	void K7_aCallThatUseRefusesInEitherOrWithStaysRefused() {
		assertCallStaysRefused("procedure-pre-either", "self.q(3)");
		assertCallStaysRefused("procedure-pre-with", "self.q(x)");
	}
}
