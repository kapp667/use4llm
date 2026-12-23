package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.TlcVerdict;

/**
 * A process step that calls an operation whose body holds no label runs it as USE does: where USE runs every step, the
 * generated spec reaches the states that USE reaches, and where USE rejects a state, the same invariant is violated.
 */
class OperationCallTest {
	private static TlcVerdict broken(String model, String from, String to) {
		return ClaimScript.broken(model, ClaimScript.modelEdit("Edit of " + model, model, from, to)).orElseThrow();
	}

	/** The plugin passes with as many states as USE reaches with {@code step}. */
	private static void assertStatesOfUse(ClaimScript claim, String model) {
		claim.assertPass(UseStates.count(model, "Worker1", "Worker2"));
	}

	private static void assertInvariant(String name, TlcVerdict verdict) {
		assertEquals(name, assertInstanceOf(InvariantViolated.class, verdict, verdict.toString()).name());
	}

	@Test
	void C1_theCallersLocalsKeepTheirValuesOverACallWithTheSameNames() {
		String model = "calls/call-holds";
		assertStatesOfUse(ClaimScript.withExitCode(model), model);
		// A plugin that leaves the callee's local x to the caller reads the new value of the hub there.
		assertInvariant("Kept", broken(model, "self.k := t + x;", "self.k := t + self.hub.n;"));
	}

	@Test
	void C5_anInvariantIsViolatedAfterTheCallThatBreaksIt() {
		ClaimScript.withExitCode("calls/call-invariant").assertViolated(4, "Sum");
	}

	@Test
	void C6_twoCallsInOneStepBothRun() {
		String model = "calls/call-two";
		ClaimScript claim = ClaimScript.of(model);
		assertStatesOfUse(claim, model);
		assertTrue(claim.run().lines().contains("-> 6 : Integer"), claim.run().transcript());
	}

	@Test
	void C7_anOperationThatCallsTwoMoreChecksItsPostconditionAgainstItsOwnStart() {
		String model = "calls/call-nested";
		ClaimScript claim = ClaimScript.of(model);
		assertStatesOfUse(claim, model);
		assertTrue(claim.run().lines().contains("-> 26 : Integer"), claim.run().transcript());
		TlcVerdict current = broken(model, "self.n@pre + 2 * x + 11", "self.n + 2 * x + 11");
		assertInstanceOf(EvaluationError.class, current, "@pre as the current value: " + current);
	}

	@Test
	void C9_aPostconditionReadsTheParameterAsTheBodyLeftIt() {
		String model = "calls/call-parameter";
		assertStatesOfUse(ClaimScript.of(model), model);
	}

	@Test
	void C10_callsAfterAwaitInEitherWithAndIfReachTheViolationThatUseReaches() {
		ClaimScript.of("calls/call-branches").assertViolated(6, "Sum");
	}

	@Test
	void C12_aCalleeCreatesAnObjectLinksItAndReadsThePreState() {
		String model = "calls/call-links";
		assertStatesOfUse(ClaimScript.of(model), model);
	}

	@Test
	void C14_aLabelledOperationCalledAsAProcedureMakesTheCall() {
		String model = "calls/call-from-procedure";
		assertStatesOfUse(ClaimScript.of(model), model);
	}

	@Test
	void C15_aCallInALabelledWhileRunsAtEachTurn() {
		String model = "calls/call-loop";
		// The loop counter x is a local, which USE's state does not show: the count is the specification's.
		UseStates.count(model, "Worker1", "Worker2");
		ClaimScript.of(model).assertPass(25);
	}

	@Test
	void C16_aCalleeOfTheProcessClassAssignsAttributesOfAnotherObject() {
		String model = "calls/call-on-self";
		assertStatesOfUse(ClaimScript.of(model), model);
	}

	@Test
	void C17_aCallersLocalKeepsItsValueAndTheCalleesLocalStartsUndefined() {
		String model = "calls/call-local-kept";
		assertStatesOfUse(ClaimScript.of(model), model);
		// The callee's t is 7 at the first call: a caller that reads it instead of its own breaks the invariant.
		assertInvariant("Own", broken(model, "self.k := t", "self.k := 7"));
	}

	@Test
	void C19_anUndefinedArgumentIsNoError() {
		String model = "calls/call-undefined-argument";
		assertStatesOfUse(ClaimScript.of(model), model);
	}

	@Test
	void C24_preOfAnUndefinedObjectHoldsAsInUse() {
		String model = "calls/contract-pre-of-undefined";
		assertStatesOfUse(ClaimScript.of(model), model);
	}

	@Test
	void C27_aFairProcessMakesTheCallAndStopsForItsContract() {
		String model = "calls/call-fair";
		assertStatesOfUse(ClaimScript.of(model), model);
		ClaimScript.withExitCode("calls/call-fair-pre").assertStopsForTheContractThatUseReports();
	}
}
