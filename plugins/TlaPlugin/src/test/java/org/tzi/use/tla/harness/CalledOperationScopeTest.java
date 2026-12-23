package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;

/**
 * The scope line names each operation that a process calls and that no step ran to its end, and a run with such a name is
 * a partial pass. USE's own check judges the states, and USE's {@code step} walks them: where the two sides translate the
 * same thing, the generated spec has as many states as USE reaches. A broken variant of an object claim writes the object
 * of a one-letter class under the name that TLC reads as a typed model value.
 */
class CalledOperationScopeTest {
	private static final String[] WORKERS = {"Worker1", "Worker2"};
	private static final String[] TWO_PHASE = {"ResourceManager1", "ResourceManager2", "ResourceManager3", "TransactionManager1"};

	private static ClaimScript run(String model) {
		return ClaimScript.withExitCode("scope/" + model);
	}

	private static int statesOfUse(String model, String[] processes) {
		return UseStates.count("scope/" + model, processes);
	}

	/** The scope line and the verdict file name the same operations, and no line of TLC's own reports reaches the user. */
	private static void assertScope(ClaimScript claim, List<String> neverRan, int states) {
		String transcript = claim.run().transcript();
		List<String> scope = claim.run().matching("tla: scope ");
		assertEquals(1, scope.size(), transcript);
		String names = neverRan.isEmpty() ? "none" : String.join(",", neverRan);
		assertTrue(scope.get(0).endsWith(" never_enabled=" + names + " distinct_states=" + states + " initial_states=1"), transcript);
		assertEquals(neverRan, claim.verdict().get("never_enabled"), transcript);
		assertEquals(List.of(), claim.run().matching("tla: ran"), transcript);
	}

	private static void assertNeverRan(String model, int states, String... operations) {
		ClaimScript claim = run(model);
		claim.assertUseAccepts();
		assertEquals(List.of("Error: tla: PARTIAL_PASS the run did not cover " + String.join(",", operations)), claim.errors(),
				claim.run().transcript());
		claim.assertOutcome("partial_pass", 3);
		assertEquals(states, ((Number) claim.verdict().get("distinct_states")).intValue(), claim.run().transcript());
		assertScope(claim, List.of(operations), states);
	}

	private static void assertAllRan(String model, int states) {
		ClaimScript claim = run(model);
		claim.assertPass(states);
		assertScope(claim, List.of(), states);
	}

	@Test
	void A1_anOperationThatNoProcessCanReachIsNamed() {
		assertNeverRan("twophase-faulty-scope", statesOfUse("twophase-faulty-scope", TWO_PHASE), "ResourceManager::rcvAbortMsg");
	}

	/** 288 is the state count of the public TLA+ reference of two-phase commit. */
	@Test
	void A2_theCorrectTargetModelPassesAndRunsEveryOperation() {
		assertAllRan("twophase", 288);
	}

	@Test
	void A3_theFaultyTargetModelStillViolatesNoDeadlock() {
		run("twophase-faulty").assertViolated(3, "NoDeadlock");
	}

	@Test
	void A4_aCallInABranchThatIsNeverTakenIsNamed() {
		assertNeverRan("scope-if", statesOfUse("scope-if", WORKERS), "Hub::clear");
	}

	@Test
	void A5_aCallInTheBodyOfACalledOperationIsNamed() {
		assertNeverRan("scope-nested", statesOfUse("scope-nested", WORKERS), "Hub::clear");
	}

	@Test
	void A6_aCallAfterAnAwaitThatNeverHoldsIsNamed() {
		assertNeverRan("scope-blocked", statesOfUse("scope-blocked", WORKERS), "Hub::reset");
	}

	@Test
	void A7_anInvariantThatReadsWhetherAStepIsEnabledRunsNoCall() {
		assertNeverRan("scope-enabled", statesOfUse("scope-enabled", WORKERS), "Hub::clear");
	}

	@Test
	void A8_aProcedureThatIsNeverCalledAndItsCalleeAreNamed() {
		assertNeverRan("scope-procedure", statesOfUse("scope-procedure", WORKERS), "Hub::clear", "Worker::twice");
	}

	/** The settings step is an action of its own, which no {@code step} of a process takes: USE gives no count here. */
	@Test
	void A9_anOperationThatRunsAsASettingsStepIsNotNamed() {
		assertAllRan("scope-settings-step", 21);
	}

	@Test
	void A10_aModelWhoseEveryCallRunsNamesNothing() {
		assertAllRan("scope-all", statesOfUse("scope-all", WORKERS));
	}

	/** The object of the one-letter class without its prefix, as TLC would read a typed model value. */
	private static SpecChange objectWithoutPrefix() {
		return ClaimScript.textEdit("ObjectWithoutPrefix", "\\bObject_C_", "C_");
	}

	@Test
	void B1_anObjectOfAOneLetterClassComparesWithEveryOtherKind() {
		run("object-one-letter").assertPass(2);
		assertFalse(ClaimScript.broken("scope/object-one-letter", objectWithoutPrefix()).filter(NoError.class::isInstance).isPresent(),
				"TLC takes C_1 for a typed model value and gives no verdict");
	}

	@Test
	void B2_anObjectOfAOneLetterClassBreaksAnInvariantWhereUseDoes() {
		run("object-one-letter-violated").assertViolated(1, "Text");
		assertFalse(ClaimScript.broken("scope/object-one-letter-violated", objectWithoutPrefix()).filter(InvariantViolated.class::isInstance).isPresent(),
				"TLC takes C_1 for a typed model value and gives no verdict");
	}
}
