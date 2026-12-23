package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * An enumeration type and its literals mean in the generated spec what they mean in USE. USE's own check judges the
 * states that the script of each model reaches. A broken variant of a claim gives a literal no type in its name.
 */
class EnumerationTest {
	/** Two literals of one name and of two types are one value: the alarm takes the type of the door. */
	private static ProgramChange literalWithoutItsType(String model) {
		return ClaimScript.modelEdit("LiteralWithoutItsType", model, "alarm : Alarm init: Alarm::open", "alarm : Door init: Door::open");
	}

	@Test
	void E1_literalsInAnInitAPreconditionAnAssignmentAndAnInvariantPass() {
		ClaimScript claim = ClaimScript.withExitCode("enumeration/enum-machine");
		claim.assertPass(3);
		assertEquals("translated", claim.slice("Door").get("status"), claim.verdict().toString());
		assertEquals("translated", claim.slice("Alarm").get("status"), claim.verdict().toString());
	}

	@Test
	void E2_aCallThatBreaksAnInvariantOverALiteralIsAViolation() {
		ClaimScript.withExitCode("enumeration/enum-violated").assertViolated(1, "Shut");
	}

	@Test
	void E3_literalsOfTwoTypesDifferFromEachOtherFromATextAnIntegerAndAnObject() {
		String model = "enumeration/enum-shared";
		ClaimScript.of(model).assertPass(2);
		assertInstanceOf(InvariantViolated.class, ClaimScript.broken(model, literalWithoutItsType(model)).orElseThrow());
	}

	@Test
	void E4_twoLiteralsOfOneNameAndTwoTypesAreNotEqual() {
		String model = "enumeration/enum-shared-violated";
		ClaimScript.of(model).assertViolated(0, "Same");
		assertInstanceOf(NoError.class, ClaimScript.broken(model, literalWithoutItsType(model)).orElseThrow());
	}

	@Test
	void E5_literalsOfOneLetterTypesCompareWithEveryOtherKind() {
		String model = "enumeration/enum-one-letter";
		ClaimScript.of(model).assertPass(2);
		SpecChange noPrefix = ClaimScript.textEdit("OneLetterWithoutPrefix", "\\bEnum_([EF])_", "$1_");
		assertFalse(ClaimScript.broken(model, noPrefix).filter(NoError.class::isInstance).isPresent(),
				"TLC takes E_a for a typed model value and gives no verdict");
	}

	@Test
	void E6_anAttributeWithNoValueIsNoLiteral() {
		ClaimScript.of("enumeration/enum-undefined").assertViolated(1, "NeverOpen");
	}

	@Test
	void E7_aParameterWithNoDomainRangesOverEveryLiteralAndTheUndefinedValue() {
		ClaimScript.of("enumeration/enum-param").assertPass(3, "Error: precondition false in operation call `Machine::put(self:Machine1, d:null)'.");
	}

	@Test
	void E8_aProcessThatReadsLiteralsBreaksAnInvariantWhereUseDoes() {
		ClaimScript.of("enumeration/enum-process").assertViolated(4, "NotAll");
	}

	@Test
	void E9_aProcessThatReadsLiteralsReachesTheStatesThatStepReaches() {
		ClaimScript.of("enumeration/enum-process-holds").assertPass(36);
	}

	@Test
	void E10_aRefinementMapThatGivesALiteralHoldsWhereUseRefusesNoStep() {
		ClaimScript.of("enumeration/enum-refines").assertPass(17);
	}

	@Test
	void E11_aRefinementMapThatGivesALiteralFailsAtTheStepThatUseRefuses() {
		ClaimScript claim = ClaimScript.withExitCode("enumeration/enum-refines-violated");
		String refused = "Error: Step of Inc1 does not refine atomic: the mapped value of Counter1.gate goes from Gate::free to Gate::taken,";
		assertEquals(1, claim.useErrors().size(), claim.run().transcript());
		assertTrue(claim.useErrors().get(0).startsWith(refused), claim.run().transcript());
		long steps = Env.resource("enumeration/enum-refines-violated.cmd").lines().filter(l -> l.startsWith("step ")).count();
		assertEquals(List.of("Error: tla: PROPERTY_VIOLATED Refines after " + steps + " steps"), claim.errors(), claim.run().transcript());
		claim.assertOutcome("property_violated", 13);
	}

	@Test
	void E12_aLiteralInATupleIsReadBack() {
		ClaimScript.of("enumeration/enum-tuple").assertPass(3);
	}

	@Test
	void E13_aLiteralAndAnAttributeThatGetOneGeneratedNameAreRefused() {
		ClaimScript claim = ClaimScript.withExitCode("enumeration/enum-clash");
		assertEquals(List.of(), claim.useErrors(), claim.run().transcript());
		String clash = "Machine_door::open and Machine::door_open both map to Machine_door_open is not supported.";
		assertTrue(claim.errors().stream().anyMatch(l -> l.startsWith("Error: tla: NAME_CLASH ") && l.endsWith(clash)), claim.run().transcript());
		claim.assertOutcome("refused", 4);
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(claim.cwd()), claim.run().transcript());
	}
}
