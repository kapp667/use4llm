package org.tzi.use.tla.harness;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.XModel;

/**
 * A parameter that the body of an operation assigns can hold an undefined value, whatever its domain holds. Each claim runs
 * the call and USE's own check, then {@code tla -check} on the same model.
 */
class AssignedParameterTest {
	private static final String VIOLATED = "Error: tla: INVARIANT_VIOLATED I after 2 steps";

	/** The model whose operation go runs this body, and the call of go with p true. */
	private static Judged called(String invariant, String body) {
		return XModel.of("I: " + invariant).withOperations("""
				  @tla(calls="1", param_p="true")
				  go(p : Boolean) begin %s end
				""".formatted(body)).judged("!c.go(true)", "check");
	}

	/** Sets p to an attribute, then x to 1 or 2 by the condition on p. */
	private static String assigned(String attribute, String condition) {
		return "p := self." + attribute + "; label L2: self.x := if " + condition + " then 1 else 2 endif";
	}

	@Test
	void P1_anAssignedParameterThatIsUndefinedTakesTheElseBranch() {
		called("self.x = 0 or self.x = 2", assigned("u", "p")).assertRejects("I").assertStops(VIOLATED, 12);
	}

	@Test
	void P2_aPassOfUseOverAnUndefinedAssignedParameterIsAPass() {
		called("self.x <> 2", assigned("u", "p")).assertPassAsInUse();
	}

	@Test
	void P3_theNegationOfAnUndefinedAssignedParameterTakesTheElseBranch() {
		called("self.x = 0 or self.x = 2", assigned("u", "not p")).assertRejects("I").assertStops(VIOLATED, 12);
	}

	@Test
	void P4_anAssignedParameterThatIsDefinedPasses() {
		called("self.x < 2", assigned("b", "p")).assertPassAsInUse();
	}

	@Test
	void P5_anUnassignedParameterKeepsTheValueOfItsDomain() {
		called("self.x < 1", "self.x := 0; label L2: self.x := if p then 1 else 2 endif").assertRejects("I")
				.assertStops(VIOLATED, 12);
	}
}
