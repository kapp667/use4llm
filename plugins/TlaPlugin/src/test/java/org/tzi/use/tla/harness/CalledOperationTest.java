package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * What a process step that calls an operation stops for or refuses: every condition of the contract counts, a statement
 * that USE cannot run is not lost, and a call does not make the plugin drop a refusal.
 */
class CalledOperationTest {
	@Test
	void aFalsePostconditionAfterATrueOneStopsTheRun() {
		ClaimScript.withExitCode("calls/call-second-post").assertStopsForTheContractThatUseReports();
	}

	@Test
	void aFalsePreconditionAfterATrueOneStopsTheRun() {
		ClaimScript.of("calls/call-second-pre").assertStopsForTheContractThatUseReports();
	}

	@Test
	void aLinkThatACalledOperationInsertsTwiceStopsTheRunThoughAnotherBranchCanRun() {
		ClaimScript claim = ClaimScript.of("calls/call-link-twice");
		assertEquals(List.of("Error: Link `Has' between (Hub1,Worker1) already exist. The step of Worker1 is undone."), claim.useErrors(),
				claim.run().transcript());
		assertEquals(1, claim.errors().size(), claim.run().transcript());
		assertTrue(claim.errors().get(0).startsWith("Error: tla: EVALUATION_ERROR Hub::add: the link of Has "), claim.run().transcript());
		claim.assertOutcome("evaluation_error", 14);
	}

	@Test
	void aPostconditionOfTheInitOperationIsRefusedThoughAProcessAlsoCallsIt() {
		ClaimScript claim = ClaimScript.of("calls/init-post-also-called");
		assertEquals(List.of("World::boot: postcondition none failed"), claim.useFailedContracts(), claim.run().transcript());
		assertTrue(claim.errors().contains("Error: tla: POSTCONDITION World::boot: postcondition of World::boot is not supported."),
				claim.run().transcript());
		claim.assertRemoved("World::boot", "code", "POSTCONDITION");
		claim.assertOutcome("refused", 4);
	}

	@Test
	void aCalledOperationThatCanCreateAnObjectOfAProcessClassIsRefused() {
		ClaimScript claim = ClaimScript.of("calls/refuse-late-creation");
		assertEquals(List.of(), claim.useErrors(), claim.run().transcript());
		assertEquals(List.of("Error: tla: LATE_PROCESS_CREATION Hub::tick: a step that can create an instance of the process class Worker "
				+ "(the process set is fixed in the initial state) is not supported."), claim.errors(), claim.run().transcript());
		claim.assertOutcome("refused", 4);
	}
}
