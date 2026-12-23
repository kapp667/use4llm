package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.TlcVerdict;

/**
 * Where USE reports a step with a call as an error and undoes it, the plugin stops with an evaluation error that names the
 * same failed condition. Such a step neither disappears nor leaves a pass.
 */
class OperationCallStopTest {
	private static TlcVerdict broken(String model, String from, String to) {
		return ClaimScript.broken(model, ClaimScript.modelEdit("Edit of " + model, model, from, to)).orElseThrow();
	}

	private static void assertMutantPasses(String model, String from, String to) {
		TlcVerdict verdict = broken(model, from, to);
		assertInstanceOf(NoError.class, verdict, "the edit of " + model + " still stops TLC: " + verdict);
	}

	private static void assertStopsForTheContract(String model) {
		ClaimScript.of(model).assertStopsForTheContractThatUseReports();
	}

	/** USE says that an expression is undefined and undoes the step; the plugin names what reads it. */
	private static void assertStopsOnUndefined(String model, String expression, String message) {
		ClaimScript claim = ClaimScript.of(model);
		assertEquals(1, claim.useErrors().size(), claim.run().transcript());
		assertTrue(claim.useErrors().get(0).startsWith("Error: The value of expression `" + expression + "' is undefined."), claim.run().transcript());
		claim.assertStops(message);
	}

	@Test
	void C2_aFalsePreconditionStopsTheRun() {
		ClaimScript.withExitCode("calls/call-pre").assertStopsForTheContractThatUseReports();
	}

	@Test
	void C3_aFalsePreconditionStopsTheRunThoughAnotherBranchCanRun() {
		String model = "calls/call-pre-branch";
		ClaimScript claim = ClaimScript.of(model);
		assertTrue(claim.run().lines().contains("Process Worker2 is done."), "USE runs the other branch:\n" + claim.run().transcript());
		claim.assertStopsForTheContractThatUseReports();
		// A precondition read as a guard only disables the branch, and the run passes.
		assertMutantPasses(model, "either self.hub.add(1)", "either await self.hub.n < 1; self.hub.add(1)");
	}

	@Test
	void C4_aFalsePostconditionStopsTheRun() {
		String model = "calls/call-post";
		assertStopsForTheContract(model);
		assertMutantPasses(model, "  post grown: self.n = self.n@pre + 1\n", "");
	}

	@Test
	void C8_thePreconditionOfAnInnerCallStopsTheRun() {
		assertStopsForTheContract("calls/call-nested-pre");
	}

	@Test
	void C11_aFalsePreconditionOfACallInABranchStopsTheRun() {
		assertStopsForTheContract("calls/call-branches-pre");
	}

	@Test
	void C13_preReadsTheStateBeforeTheInsertion() {
		String model = "calls/call-links-post";
		assertStopsForTheContract(model);
		assertMutantPasses(model, "self.jobs = self.jobs@pre", "self.jobs = self.jobs");
	}

	@Test
	void C18_aQueryInBothConditionsStopsTheRunAtThePreconditionThatUseNames() {
		assertStopsForTheContract("calls/call-precondition-query");
	}

	@Test
	void C20_anUndefinedReceiverStopsTheRun() {
		assertStopsOnUndefined("calls/call-undefined-receiver", "self.hub.last.hub", "Worker::run: the receiver of the call of Hub::mark is undefined");
	}

	@Test
	void C21_anAssignmentToAnUndefinedObjectInACalleeStopsTheRun() {
		String model = "calls/call-undefined-in-body";
		assertStopsOnUndefined(model, "w", "Hub::bump: the object of the assignment to Worker::k is undefined");
		TlcVerdict blocked = broken(model, "label A: self.hub.bump", "label A: await self.hub.last.isDefined(); self.hub.bump");
		assertInstanceOf(Deadlock.class, blocked, "a step that only blocks: " + blocked);
	}

	@Test
	void C22_anErrorInACalleeStopsTheRunThoughAnotherBranchCanRun() {
		String model = "calls/call-undefined-branch";
		assertStopsOnUndefined(model, "w", "Hub::bump: the object of the assignment to Worker::k is undefined");
		assertMutantPasses(model, "either self.hub.bump(self.hub.last)", "either await self.hub.last.isDefined(); self.hub.bump(self.hub.last)");
	}

	@Test
	void C23_anUndefinedConditionFailsBeforeAndAfterTheBody() {
		assertStopsForTheContract("calls/contract-undefined-pre");
		String post = "calls/contract-undefined-post";
		assertStopsForTheContract(post);
		assertMutantPasses(post, "  post known: self.w.k = 0\n", "");
	}

	@Test
	void C25_aFalseAssertInACalleeStopsTheRun() {
		ClaimScript claim = ClaimScript.of("calls/contract-assert");
		List<String> said = claim.run().lines();
		int at = said.indexOf("Error: Assertion `(x < 2)' is false.");
		assertTrue(at >= 0, claim.run().transcript());
		Matcher message = Pattern.compile("\\s*(.*) The step of \\w+ is undone\\.").matcher(said.get(at + 1));
		assertTrue(message.matches(), claim.run().transcript());
		claim.assertStops("Hub::go: assertion '" + message.group(1) + "' failed");
	}

	@Test
	void C26_anArgumentThatTheCalleeNeverReadsIsStillEvaluated() {
		ClaimScript claim = ClaimScript.of("calls/argument-over-end");
		Matcher end = Pattern.compile("expected link set size 1 at association end `(\\w+)', found: 2").matcher(claim.run().transcript());
		assertTrue(end.find(), claim.run().transcript());
		claim.assertStops("Extra::" + end.group(1) + " joins one object to several, over its multiplicity");
	}

	@Test
	void C28_theCallOfAnOperationThatIsAlsoASettingsStepChecksItsPrecondition() {
		assertStopsForTheContract("calls/call-of-settings-step");
	}
}
