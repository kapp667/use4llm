package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A step of a process that USE refuses with an error stops the run with an evaluation error that names the operation and
 * the cause, as in a called operation. It is neither a step that disappears from a pass nor a deadlock. USE runs the step
 * first, in the same session.
 */
class RefusedStepTest {
	private static final String NEXT_UNDEFINED = "The value of expression `self.next' is undefined.";
	private static final String ASSIGNMENT = "Worker::run: the object of the assignment to Worker::k is undefined";
	private static final String LINK = "Worker::run: the link of Follows has an undefined end or exists already";

	/** The line with which USE reports the error {@code cause} of a step of {@code process}. */
	private static String undone(String cause, String process) {
		return "Error: " + cause + " The step of " + process + " is undone.";
	}

	private static void assertStopsWhereUseRefuses(ClaimScript claim, String cause, String process, String message) {
		assertEquals(List.of(undone(cause, process)), claim.useErrors().stream().distinct().toList(), claim.run().transcript());
		claim.assertStops(message);
		assertEquals(message, claim.verdict().get("message"), claim.run().transcript());
	}

	private static void assertStopsWhereUseRefuses(String model, String cause, String process, String message) {
		assertStopsWhereUseRefuses(ClaimScript.of("refused/" + model), cause, process, message);
	}

	/** USE reports one refused precondition, and the plugin stops for the same condition of the same operation. */
	private static void assertStopsForTheRefusedPrecondition(String model, String call) {
		ClaimScript claim = ClaimScript.of("refused/" + model);
		assertEquals(List.of(undone("precondition false in operation call `" + call + "'.", "W1")), claim.useErrors(), claim.run().transcript());
		claim.assertStopsForTheContractThatUseReports();
	}

	@Test
	void R1_anAssignmentToAnUndefinedObjectStopsTheRun() {
		assertStopsWhereUseRefuses(ClaimScript.withExitCode("refused/body-assign"), NEXT_UNDEFINED, "Worker1", ASSIGNMENT);
	}

	@Test
	void R2_anInsertionOfALinkThatExistsStopsTheRun() {
		assertStopsWhereUseRefuses("body-link", "Link `Follows' between (Worker1,Worker1) already exist.", "Worker1", LINK);
	}

	@Test
	void R3_anInsertionWithAnUndefinedEndStopsTheRun() {
		assertStopsWhereUseRefuses("body-link-undefined", "The value of rValue `self.next' is undefined.", "Worker1", LINK);
	}

	@Test
	void R4_aWithOverAnUndefinedRangeStopsTheRun() {
		assertStopsWhereUseRefuses("body-with", "The range of `with x in self.w' is undefined.", "Worker1", "Worker::run: the range of with x is undefined");
	}

	@Test
	void R5_aFairProcessWithATemporalPropertyStopsTheRun() {
		assertStopsWhereUseRefuses("body-fair", NEXT_UNDEFINED, "Worker1", ASSIGNMENT);
	}

	@Test
	void R6_theErrorIsReportedAndNotADeadlock() {
		assertStopsWhereUseRefuses("body-deadlock", NEXT_UNDEFINED, "Worker1", ASSIGNMENT);
	}

	@Test
	void R7_aStatementOfALabelledOperationThatAProcessCallsStopsTheRun() {
		assertStopsWhereUseRefuses("procedure-step", NEXT_UNDEFINED, "Worker1", "Worker::sub: the object of the assignment to Worker::k is undefined");
	}

	@Test
	void R8_aStepOfARefinesAtomicModelStopsTheRun() {
		assertStopsWhereUseRefuses("refines-stop", "The value of expression `self.hub' is undefined.", "Worker2",
				"Worker::run: the object of the assignment to Hub::n is undefined");
	}

	@Test
	void R9_aCallOfALabelledOperationOnAnUndefinedReceiverStopsTheRun() {
		assertStopsWhereUseRefuses("procedure-receiver", NEXT_UNDEFINED, "Worker1", "Worker::run: the receiver of the call of Worker::sub is undefined");
	}

	@Test
	void R10_aFalsePreconditionOfACallThatStandsFirstInItsStepStopsTheRun() {
		assertStopsForTheRefusedPrecondition("procedure-pre-top", "W::q(self:W1, x:3)");
	}

	@Test
	void R11_aFalsePreconditionOfACallThatFollowsAStatementStopsTheRun() {
		assertStopsForTheRefusedPrecondition("procedure-pre-after", "W::q(self:W1, x:3)");
	}

	@Test
	void R12_aFalsePreconditionOfACallInAnIfStopsTheRun() {
		assertStopsForTheRefusedPrecondition("procedure-pre-if", "W::q(self:W1, x:3)");
	}

	@Test
	void R13_aFalsePreconditionOfACallThatALabelledOperationMakesStopsTheRun() {
		assertStopsForTheRefusedPrecondition("procedure-pre-nested", "W::q(self:W1, x:3)");
	}

	@Test
	void R14_aPreconditionThatAnUndefinedArgumentLeavesUndefinedStopsTheRun() {
		assertStopsForTheRefusedPrecondition("procedure-pre-argument", "W::r(self:W1, w:null)");
	}

	@Test
	void anUndefinedNavigationStopsTheRunThoughAnotherBranchCanRun() {
		ClaimScript claim = ClaimScript.of("refused/direct-undefined-branch");
		assertEquals(1, claim.useErrors().size(), claim.run().transcript());
		assertTrue(claim.useErrors().get(0).startsWith("Error: The value of expression `self.hub.last"), claim.run().transcript());
		claim.assertStops(ASSIGNMENT);
	}
}
