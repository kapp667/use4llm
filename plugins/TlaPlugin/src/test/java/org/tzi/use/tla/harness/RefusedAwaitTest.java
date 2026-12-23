package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * An await whose condition is undefined in a process is an error that stops the run. An await whose condition is false
 * holds the step. USE runs the step first, in the same session, and says which of the two it is.
 */
class RefusedAwaitTest {
	private static final String TOP = "W::run: the condition of an await is undefined";
	private static final String NEXT_POSITIVE = "(self.next.k > 0)";

	private static String undefinedInUse(String condition, String process) {
		return "Error: Await condition `" + condition + "' is undefined. The step of " + process + " is undone.";
	}

	private static void assertStopsOnAnUndefinedAwait(ClaimScript claim, String condition, String process, String message) {
		assertEquals(List.of(undefinedInUse(condition, process)), claim.useErrors(), claim.run().transcript());
		claim.assertStops(message);
	}

	/** USE holds a step whose await is the first statement, and says so without an error. */
	private static ClaimScript blockedInUse(String model, String blockedAt) {
		ClaimScript claim = ClaimScript.of("refused/" + model);
		assertEquals(1, claim.run().matching("Process W1 blocked at await " + blockedAt).size(), claim.run().transcript());
		assertEquals(List.of(), claim.useErrors(), claim.run().transcript());
		return claim;
	}

	/** USE disables only the branch that the step chose, and the plugin passes with {@code states} states. */
	private static void assertFalseAwaitDisablesTheBranch(String model, int states) {
		ClaimScript claim = ClaimScript.of("refused/" + model);
		claim.assertPass(states, "Error: Await `(self.next.k = 0)' is false: the chosen branch is disabled. The step of W1 is undone.");
	}

	/** USE runs neither call, and the plugin leaves the called operation out and covers nothing. */
	private static void assertStaysRefused(String model, String useError) {
		ClaimScript claim = ClaimScript.of("refused/" + model);
		assertEquals(1, claim.useErrors().size(), claim.run().transcript());
		assertTrue(claim.useErrors().get(0).startsWith(useError), claim.run().transcript());
		assertTrue(claim.errors().get(0).startsWith("Error: tla: ONLY_INITIAL_STATES "), claim.run().transcript());
		claim.assertRemoved("W::sub", "code", "UNKNOWN_STATEMENT");
		claim.assertOutcome("refused", 4);
	}

	@Test
	void W1_anUndefinedAwaitAtTheStartOfAStepStopsTheRun() {
		assertStopsOnAnUndefinedAwait(ClaimScript.withExitCode("refused/await-top-undefined"), NEXT_POSITIVE, "W1", TOP);
		assertStopsOnAnUndefinedAwait(ClaimScript.of("refused/body-await"), "self.b", "Worker1", "Worker::run: the condition of an await is undefined");
	}

	@Test
	void W2_anUndefinedAwaitInEitherStopsTheRunThoughTheOtherBranchCanRun() {
		assertStopsOnAnUndefinedAwait(ClaimScript.of("refused/await-either-undefined"), NEXT_POSITIVE, "W1", TOP);
	}

	@Test
	void W3_anUndefinedAwaitInWithStopsTheRun() {
		assertStopsOnAnUndefinedAwait(ClaimScript.of("refused/await-with-undefined"), NEXT_POSITIVE, "W1", TOP);
	}

	@Test
	void W4_anUndefinedAwaitInALabelledOperationStopsTheRun() {
		assertStopsOnAnUndefinedAwait(ClaimScript.of("refused/await-procedure-undefined"), NEXT_POSITIVE, "W1",
				"W::sub: the condition of an await is undefined");
	}

	@Test
	void W5_aFalseAwaitAtTheStartOfAStepHoldsIt() {
		blockedInUse("await-top-false", "(self.next.k = 0).").assertPass(2);
	}

	@Test
	void W6_aFalseAwaitInEitherDisablesItsBranch() {
		assertFalseAwaitDisablesTheBranch("await-either-false", 3);
	}

	@Test
	void W7_aFalseAwaitInWithDisablesItsChoice() {
		assertFalseAwaitDisablesTheBranch("await-with-false", 2);
	}

	@Test
	void W8_aFalseAwaitInALabelledOperationHoldsItAndLeavesTheOperationNeverEnabled() {
		ClaimScript claim = blockedInUse("await-procedure-false", "(self.next.k = 0) in W::sub.");
		claim.assertPartialPass();
		assertEquals(3, ((Number) claim.verdict().get("distinct_states")).intValue(), claim.run().transcript());
		assertEquals(List.of("W::sub"), claim.verdict().get("never_enabled"), claim.run().transcript());
	}

	@Test
	void anAwaitInACalledOperationWithoutALabelStaysRefused() {
		assertStaysRefused("await-called-undefined", undefinedInUse(NEXT_POSITIVE, "W1"));
		assertStaysRefused("await-called-false", "Error: Call `self.sub()' blocked at `await (self.next.k = 0)' inside another call");
	}
}
