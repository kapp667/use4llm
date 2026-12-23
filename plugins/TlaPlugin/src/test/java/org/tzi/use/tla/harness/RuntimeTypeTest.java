package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.XModel;

/**
 * USE's {@code =} reads the types that built its operands, and two values whose types do not conform are unequal, also when
 * their contents are equal. Where the plugin cannot tell, the element leaves the slice and the run does not pass. Each claim
 * runs USE's own check, then {@code tla -check} on the same model.
 */
class RuntimeTypeTest {
	private static final String CAUSE = "UNKNOWN_OPERATION";

	/** The operand that is built from objects or from integers, by the flag b, compared with the other one. */
	private static String branches(String kind, String other) {
		return "(if self.b then " + kind + "{self}->select(z|z.x > 5) else " + kind + "{1} endif) = " + other;
	}

	/** Two attributes of one tuple type, whose values the setup and the operations build. */
	private static XModel tuples(String invariant, String setup) {
		return XModel.of("I: " + invariant).withAttributes("""
				  t : Tuple(p : Integer, q : Integer)
				  k : Tuple(p : Integer, q : Integer)
				  n : Integer
				""").withSetup(setup);
	}

	private static final String SAME_TUPLES = "self.t := Tuple{p = 1, q = 1}; self.k := Tuple{p = 1, q = 1}";

	/** Gives t and k one content and two built types. */
	private static final String SPLIT_TUPLES = "self.t := Tuple{p = null, q = self.n}; self.k := Tuple{p = self.n, q = null}";

	/** USE rejects I, and the plugin leaves it out of the slice. */
	private static void assertRefused(Judged run) {
		run.assertRejects("I").assertNotCovered(CAUSE, "C::I");
	}

	@Test
	void T1_anEqualityThatTheOperandExpressionsDoNotDecideLeavesTheSlice() {
		XModel.of("IfSets: " + branches("Set", "Set{1}->select(z|z > 5)"),
				"LetSet: let q : Set(OclAny) = Set{self}->select(z|z.x > 5) in q = Set{1}->select(z|z > 5)",
				"IfSequences: " + branches("Sequence", "Sequence{1}->select(z|z > 5)"),
				"IfNested: (if self.b then Set{Set{self}->select(z|z.x > 5)} else Set{Set{1}} endif) = Set{Set{1}->select(z|z > 5)}",
				"IfTuples: (if self.b then Tuple{p = Set{self}->select(z|z.x > 5)} else Tuple{p = Set{1}} endif)"
						+ " = Tuple{p = Set{1}->select(z|z > 5)}",
				"IfUndefined: (if self.b then Set{self.u} else Set{1} endif) = Set{self.o}")
				.withAttributes("  o : C\n")
				.judged()
				.assertRejects("IfSets", "LetSet", "IfSequences", "IfNested", "IfTuples", "IfUndefined")
				.assertNotCovered(CAUSE, "C::IfSets", "C::LetSet", "C::IfSequences", "C::IfNested", "C::IfTuples", "C::IfUndefined");
	}

	@Test
	void T2_anEqualityOfTwoAttributesBuiltWithTwoTypesLeavesTheSlice() {
		assertRefused(tuples("self.t = self.k", SPLIT_TUPLES).judged());
	}

	@Test
	void T3_anEqualityOfAValueThatAsSetBuildsLeavesTheSlice() {
		assertRefused(XModel.of("I: let q : Sequence(OclAny) = Sequence{self}->select(z|z.x > 5) in"
				+ " q->asSet() = Set{1}->select(z|z > 5)").judged());
	}

	@Test
	void T3_anEqualityOfAValueThatProductBuildsLeavesTheSlice() {
		assertRefused(XModel.of("I: let q : Set(OclAny) = Set{self}->select(z|z.x > 5) in"
				+ " q->product(Set{1}) = Set{1}->select(z|z > 5)->product(Set{1})").judged());
	}

	@Test
	void T4_anAssignmentOfAnotherOperationGivesAnAttributeAnotherType() {
		assertRefused(tuples("self.t = self.k", SAME_TUPLES).withOperations("""
				  @tla(step="call")
				  bump() begin self.x := self.x + 1; %s end
				    pre p: self.x < 2
				""".formatted(SPLIT_TUPLES)).bumped());
	}

	@Test
	void T5_anOperationThatComparesValuesBuiltElsewhereLeavesTheSlice() {
		tuples("self.x <> 2", SAME_TUPLES).withOperations("""
				  @tla(step="call")
				  aim() begin self.x := if self.t = self.k then 1 else 2 endif end
				  @tla(step="call")
				  bump() begin %s end
				""".formatted(SPLIT_TUPLES))
				.judged("!c.bump()", "!c.aim()", "check")
				.assertRejects("I")
				.assertNotCovered(CAUSE, "C::aim");
	}

	@Test
	void T6_anEqualityOfValuesBuiltWithConformingTypesPasses() {
		XModel.of("Same: (if self.b then Set{1, 2} else Set{3} endif) = Set{2, 1}",
				"Empty: Set{1}->select(z|z > 5) = Set{self.x}->reject(z|z < 5)").judged().assertPassAsInUse();
	}

	@Test
	void T7_anInequalityComparesContentsAlone() {
		XModel.of("I: (if self.b then Set{self}->select(z|z.x > 5) else Set{1} endif) <> Set{1}->select(z|z > 5)")
				.judged()
				.assertRejects("I")
				.assertStops("Error: tla: INVARIANT_VIOLATED I after 0 steps", 12);
	}
}
