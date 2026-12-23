package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** A call in a process step that the plugin does not translate is refused by name, on a model that USE runs. */
class OperationCallRefusalTest {
	/** USE loads the model, runs its script and accepts every state. */
	private static ClaimScript loaded(ClaimScript claim) {
		claim.assertUseAccepts();
		assertEquals(List.of(), claim.useErrors(), claim.run().transcript());
		return claim;
	}

	private static ClaimScript loaded(String name) {
		return loaded(ClaimScript.of("calls/" + name));
	}

	/** The plugin removes the operation with the code, and refuses the run that is left with no process. */
	private static ClaimScript assertRemoves(String name, String operation, String code) {
		ClaimScript claim = loaded(name);
		claim.assertRemoved(operation, "code", code);
		claim.assertOutcome("refused", 4);
		return claim;
	}

	@Test
	void R1_anOperationThatCanCallItself() {
		ClaimScript claim = loaded(ClaimScript.withExitCode("calls/refuse-recursive"));
		assertEquals(List.of("Error: tla: UNKNOWN_STATEMENT Hub::down: a call of Hub::down in a process step (the operation can call itself) is not supported."),
				claim.errors(), claim.run().transcript());
		claim.assertOutcome("refused", 4);
	}

	@Test
	void R2_aCalledOperationWithAResult() {
		assertRemoves("refuse-result", "Worker::run", "UNKNOWN_STATEMENT");
		assertRemoves("refuse-result-value", "Worker::run", "UNKNOWN_STATEMENT");
	}

	@Test
	void R3_aCalledOperationWithAnAwait() {
		assertRemoves("refuse-await", "Hub::wait", "UNKNOWN_STATEMENT").assertRemoved("Worker::run", "depends", "Hub::wait");
	}

	@Test
	void R4_aCalledOperationWithAChoice() {
		assertRemoves("refuse-choice", "Hub::pick", "CHOICE_OUTSIDE_PROCESS").assertRemoved("Worker::run", "depends", "Hub::pick");
	}

	@Test
	void R5_anOperationWithNoLabelThatCallsOneWithALabel() {
		assertRemoves("refuse-label", "Hub::outer", "UNKNOWN_STATEMENT").assertRemoved("Worker::run", "depends", "Hub::outer");
	}

	@Test
	void R6_aPostconditionThatCallsAQueryAtPre() {
		assertRemoves("refuse-pre-query", "Hub::add", "UNKNOWN_EXPRESSION").assertRemoved("Worker::run", "depends", "Hub::add");
	}

	@Test
	void R7_aPostconditionOfAnOperationThatIsAlsoASettingsStep() {
		assertRemoves("refuse-postcondition", "Hub::add", "POSTCONDITION");
	}

	@Test
	void R8_aCallUnderRefinesAtomic() {
		ClaimScript claim = loaded("refuse-refines");
		assertEquals(List.of("Error: tla: UNKNOWN_STATEMENT Inc::run: the atomic reading of Inc::run under refines atomic "
				+ "(an operation call, either, with, a goto other than to the next label, or an await after the first label) is not supported."),
				claim.errors(), claim.run().transcript());
		claim.assertOutcome("refused", 4);
	}

	@Test
	void R9_aCallInTheInitOperation() {
		ClaimScript claim = loaded("call-in-init");
		assertTrue(claim.errors().stream().anyMatch(l -> l.startsWith("Error: tla: EMPTY_SLICE World::boot: ")), claim.run().transcript());
		assertTrue(claim.errors().contains("Error: tla: UNKNOWN_STATEMENT World::boot: statement MObjectOperationCallStatement is not supported."),
				claim.run().transcript());
		claim.assertOutcome("refused", 4);
	}

	@Test
	void R10_aCallInASettingsStep() {
		ClaimScript claim = loaded(ClaimScript.withExitCode("calls/call-in-settings-step"));
		claim.assertPartialPass();
		claim.assertRemoved("Hub::tick", "code", "UNKNOWN_STATEMENT");
	}
}
