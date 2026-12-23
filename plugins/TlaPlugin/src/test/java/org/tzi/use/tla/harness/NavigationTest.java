package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.TlcVerdict;

/**
 * A navigation, {@code isDefined} and {@code including} mean in the generated spec what they mean in USE. USE's own
 * check of the structure and of the invariants judges the states that the script of each model reaches.
 */
class NavigationTest {
	/** Each end of the reflexive association is navigated as the other one. */
	private static final String BEFORE_AFTER = "  Node[0..1] role before\n  Node[0..1] role after\n";
	private static final String AFTER_BEFORE = "  Node[0..1] role after\n  Node[0..1] role before\n";

	private static void assertDirectionMatters(String model) {
		ProgramChange swapped = ClaimScript.modelEdit("NavigationSwapped", model, BEFORE_AFTER, AFTER_BEFORE);
		InvariantViolated verdict = assertInstanceOf(InvariantViolated.class, ClaimScript.broken(model, swapped).orElseThrow());
		assertEquals("Grows", verdict.name());
		assertEquals(1, verdict.trace().size(), "violated in the initial state: " + verdict.trace());
	}

	private static boolean violates(TlcVerdict verdict, String invariant) {
		return verdict instanceof InvariantViolated v && v.name().equals(invariant);
	}

	@Test
	void N1_bothDirectionsOfAnAssociationWithAndWithoutALinkPass() {
		ClaimScript.withExitCode("navigation/nav-holds").assertPass(3);
	}

	@Test
	void N2_anInvariantOverANavigationIsViolatedAfterTheCallThatBreaksIt() {
		ClaimScript.withExitCode("navigation/nav-violated").assertViolated(2, "Young");
	}

	@Test
	void N3_anAttributeReachedOverAMissingLinkIsAViolation() {
		ClaimScript.of("navigation/nav-undefined").assertViolated(0, "Young");
	}

	@Test
	void N4_aSecondLinkAtASingleEndIsAViolationOfTheStructureBeforeAnyInvariant() {
		String model = "navigation/nav-over-end";
		ClaimScript.of(model).assertViolated(1, "Loan_holder_mult", "Aged");
		SpecChange structureLast = ClaimScript.textEdit("StructureAfterInvariants", "(?s)INVARIANT Loan_holder_mult\\n(.*INVARIANT Aged)",
				"$1\nINVARIANT Loan_holder_mult");
		assertTrue(ClaimScript.broken(model, structureLast).filter(v -> violates(v, "Loan_holder_mult")).isEmpty(),
				"the invariant that reads the end stops TLC first");
	}

	@Test
	void N5_aBodyThatReadsASingleEndWithTwoLinksStopsWithAnEvaluationError() {
		String model = "navigation/nav-over-end-read";
		ClaimScript claim = ClaimScript.withExitCode(model);
		assertEquals(List.of("Error: Evaluation of expression `b.holder' failed due to following reason:"), claim.useErrors(), claim.run().transcript());
		assertEquals(1, claim.run().matching("expected link set size 1 at association end `holder', found: 2").size(), claim.run().transcript());
		assertEquals(1, claim.errors().size(), claim.run().transcript());
		String error = claim.errors().get(0);
		assertTrue(error.startsWith("Error: tla: EVALUATION_ERROR ") && error.contains("Loan::holder joins one object to several, over its multiplicity"),
				claim.run().transcript());
		claim.assertOutcome("evaluation_error", 14);
		ProgramChange unread = ClaimScript.modelEdit("EndNotRead", model, "r := b.holder;", "r := self;");
		assertTrue(violates(ClaimScript.broken(model, unread).orElseThrow(), "Loan_holder_mult"), "without the read only the multiplicity fails");
	}

	@Test
	void N6_aReflexiveAssociationARecursiveQueryAndAnAssignmentThroughANavigationPass() {
		String model = "navigation/nav-reflexive";
		ClaimScript.of(model).assertPass(2);
		assertDirectionMatters(model);
	}

	@Test
	void N7_aViolationOverAReflexiveNavigationComesAfterTheCallThatBreaksIt() {
		String model = "navigation/nav-reflexive-violated";
		ClaimScript.of(model).assertViolated(1, "Grows");
		assertDirectionMatters(model);
	}

	@Test
	void N8_aProcessNavigatesInAWithRangeAnAwaitABranchAndAQuery() {
		ClaimScript.of("navigation/nav-process").assertPass(5);
	}

	@Test
	void N9_aCallRecordNavigatesWhileItCreatesAndLinksAnObject() {
		ClaimScript.of("navigation/nav-records").assertPass(27);
	}

	@Test
	void N10_theSliceRemovesWhatReadsAnOrderedEndAndKeepsTheRest() {
		ClaimScript claim = ClaimScript.withExitCode("navigation/nav-slice");
		claim.assertUseAccepts();
		claim.assertPartialPass();
		claim.assertRemoved("Shelf", "code", "ORDERED_END");
		claim.assertRemoved("Pile", "depends", "Shelf");
		assertEquals("removed", claim.slice("Library::Reads").get("status"), claim.verdict().toString());
		assertEquals("translated", claim.slice("Library::Free").get("status"), claim.verdict().toString());
	}

	@Test
	void N11_includingAndIsDefinedOverObjectsAndAttributesPass() {
		ClaimScript.of("navigation/set-objects").assertPass(2);
	}

	@Test
	void N12_anAttributeOfAnUndefinedObjectHoldsWhereUseHolds() {
		ClaimScript.of("navigation/attr-of-undefined").assertPass(4);
	}

	@Test
	void N13_anAttributeOfAnUndefinedObjectIsViolatedWhereUseRejects() {
		ClaimScript.of("navigation/attr-of-undefined-violated").assertViolated(1, "X");
	}

	@Test
	void N14_anOperationOfADataTypeRemovesItsInvariantAndSaysSo() {
		ClaimScript claim = ClaimScript.of("navigation/data-type");
		claim.assertUseAccepts();
		claim.assertPartialPass();
		claim.assertRemoved("Desk::Ordered", "code", "UNKNOWN_EXPRESSION");
	}

	@Test
	void N15_theLinksOfAnAssociationAreCounted() {
		ClaimScript.of("navigation/links-all").assertViolated(0, "None");
	}

	@Test
	void N16_theLinksOfARemovedAssociationRemoveWhatCountsThem() {
		ClaimScript claim = ClaimScript.of("navigation/links-ordered");
		assertEquals(List.of(List.of("None")), claim.judged(), "USE's check\n" + claim.run().transcript());
		claim.assertPartialPass();
		claim.assertRemoved("Library::One", "depends", "Holds");
		claim.assertRemoved("Library::None", "depends", "Holds");
	}
}
