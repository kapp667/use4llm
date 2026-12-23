package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * {@code oclIsEnabled()} is false, not an evaluation error, when every choice of the next step of a process is refused,
 * and true when one can run. USE's {@code ?W1.oclIsEnabled()} and {@code check} are the judge in the same session.
 */
class RefusedEnabledTest {
	/** The answers of USE to the script's {@code ?…oclIsEnabled()} queries, in order. */
	private static List<String> enabledInUse(ClaimScript claim) {
		return claim.run().lines().stream().filter(l -> l.startsWith("-> ") && l.endsWith(" : Boolean")).map(l -> l.split(" ")[1]).toList();
	}

	/** USE answers {@code answers}, rejects Can after the step, and the plugin reports Can violated after that step. */
	private static void assertCanViolated(ClaimScript claim, String... answers) {
		assertEquals(List.of(answers), enabledInUse(claim), claim.run().transcript());
		claim.assertViolated(1, "Can");
	}

	private static void assertCanViolated(String model, String... answers) {
		assertCanViolated(ClaimScript.of("refused/" + model), answers);
	}

	/** USE accepts every invariant at each of the {@code checks} checks, and the refused step stops the run. */
	private static void assertStopsThoughUseAcceptsTheInvariants(ClaimScript claim, int checks, String cause, String process, String message) {
		assertEquals(Collections.nCopies(checks, List.of()), claim.judged(), claim.run().transcript());
		assertEquals(List.of("Error: " + cause + " The step of " + process + " is undone."), claim.useErrors(), claim.run().transcript());
		claim.assertStops(message);
	}

	@Test
	void N1_aStepThatAnUndefinedAwaitRefusesIsNotEnabled() {
		assertCanViolated(ClaimScript.withExitCode("refused/await-enabled-rejected-undefined"), "true", "false");
	}

	@Test
	void N2_aStepThatAFalseAwaitHoldsIsNotEnabled() {
		assertCanViolated("await-enabled-rejected-false", "true", "false");
	}

	@Test
	void N3_aStepWithARefusedStatementIsNotEnabled() {
		assertCanViolated("assign-enabled-rejected", "true", "false");
		assertCanViolated("enabled-link", "false");
		assertCanViolated("enabled-with", "false");
	}

	@Test
	void N4_aCallWhosePreconditionUseRefusesIsNotEnabled() {
		assertCanViolated("enabled-procedure", "false");
	}

	@Test
	void N5_aFalseAssertOrContractLeavesTheStepNotEnabled() {
		assertCanViolated("enabled-assert", "false");
		assertCanViolated("enabled-pre", "false");
		assertCanViolated("enabled-post", "false");
	}

	@Test
	void N6_anInvariantThatAcceptsTheValueFalseIsFollowedByTheErrorOfTheStep() {
		ClaimScript await = ClaimScript.of("refused/await-enabled-undefined");
		assertEquals(List.of("true", "false"), enabledInUse(await), await.run().transcript());
		assertStopsThoughUseAcceptsTheInvariants(await, 2, "Await condition `(self.next.k > 0)' is undefined.", "W1",
				"W::run: the condition of an await is undefined");
		assertStopsThoughUseAcceptsTheInvariants(ClaimScript.of("refused/body-enabled"), 2, "The value of expression `self.next' is undefined.",
				"Worker1", "Worker::run: the object of the assignment to Worker::k is undefined");
	}

	@Test
	void N7_aFalseAwaitThatTheInvariantsExpectPasses() {
		ClaimScript claim = ClaimScript.of("refused/await-enabled-false");
		assertEquals(List.of("true", "false"), enabledInUse(claim), claim.run().transcript());
		assertEquals(2, claim.judged().size(), claim.run().transcript());
		claim.assertPass(2);
	}

	@Test
	void N8_aStepWithOneBranchThatCanRunIsEnabledAndItsRefusedBranchStopsTheRun() {
		ClaimScript claim = ClaimScript.of("refused/enabled-mixed");
		assertEquals(List.of("true"), enabledInUse(claim), claim.run().transcript());
		assertStopsThoughUseAcceptsTheInvariants(claim, 1, "The value of expression `self.next' is undefined.", "W1",
				"W::run: the object of the assignment to W::k is undefined");
	}
}
