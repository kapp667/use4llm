package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.CModel;
import org.tzi.use.tla.support.Judged;

/**
 * Values of two kinds of collection are never equal in the generated spec, as in USE. Each claim runs USE's own check, then
 * {@code tla -check} on the same model. Where the static types do not decide the kinds, the invariant leaves the slice and
 * the run does not pass.
 */
class CollectionKindTest {
	private static Judged judged(String invariant) {
		return CModel.of(invariant).judged();
	}

	/** USE rejects Lt, and the plugin removes it from the slice with this cause, so the run does not pass. */
	private static void assertRemovedWhereUseRejects(String invariant, String cause) {
		Judged run = judged(invariant);
		assertEquals(List.of("tla: slice removed=C::Lt(" + cause + ") omitted=none"), run.run().matching("tla: slice removed="),
				run.run().transcript());
		run.assertStopsWhereUseRejects("Error: tla: PARTIAL_PASS the run did not cover C::Lt", 3);
	}

	@Test
	void K1_aBagIsNotASequence() {
		judged("Bag{1} = Sequence{1}").assertViolatedAsInUse(0);
	}

	@Test
	void K2_aMapIsNotASequence() {
		judged("Map{1 |-> 1} = Sequence{1}").assertViolatedAsInUse(0);
	}

	@Test
	void K3_valuesOfTwoKindsAreUnequal() {
		judged("Bag{1} <> Sequence{1} and Map{1 |-> 1} <> Bag{1}").assertPassAsInUse();
	}

	@Test
	void K4_twoUndefinedValuesOfTwoKindsAreEqual() {
		judged("oclUndefined(Bag(Integer)) = oclUndefined(Sequence(Integer))").assertPassAsInUse();
	}

	@Test
	void K5_aLiteralWithElementsOfTwoKindsLeavesTheSlice() {
		assertRemovedWhereUseRejects("Set{Bag{1}, Sequence{1}}->size() = 1", "UNKNOWN_EXPRESSION");
	}

	@Test
	void K6_anEqualityOfSetsWithElementsOfTwoTypesLeavesTheSlice() {
		assertRemovedWhereUseRejects("Set{'a'}->select(e | false) = Set{1}->select(e | false)", "UNKNOWN_OPERATION");
	}

	@Test
	void K7_valuesOfOneKindCompareAsInUse() {
		judged("Bag{1, 1, 2} = Bag{2, 1, 1} and Sequence{1} <> Sequence{1, 1} and Set{Set{1}} = Set{Set{1}}").assertPassAsInUse();
	}
}
