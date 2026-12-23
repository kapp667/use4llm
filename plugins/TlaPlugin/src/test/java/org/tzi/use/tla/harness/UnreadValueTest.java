package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.CModel;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.PModel;

/**
 * A value that USE evaluates is evaluated by the generated spec, also when nothing reads it. Each claim runs the calls and
 * USE's own check, then {@code tla -check} on the same model: what USE refuses is never a pass.
 */
class UnreadValueTest {
	private static final String REFUSED_F = "`C::f(self:p, n:7)' does not hold";

	/** USE refuses the call that evaluates f(7) and keeps x at 0, and the run stops at the same query. */
	private static void assertStopsWhereUseRefuses(CModel model, String... calls) {
		List<String> commands = new ArrayList<>(List.of(calls));
		commands.add("? self.x");
		Judged run = Judged.of(model.text(), commands.toArray(String[]::new));
		assertEquals(1, run.run().matching(REFUSED_F).size(), "USE refuses the call\n" + run.run().transcript());
		assertEquals(List.of("-> 0 : Integer"), run.run().matching("-> "), "x stays 0 in USE\n" + run.run().transcript());
		run.assertStops(CModel.F_REFUSED, 14);
	}

	private static void assertBumpStops(String invariant, String body) {
		assertStopsWhereUseRefuses(CModel.of(invariant).withBody(body), CModel.after("!p.bump()"));
	}

	@Test
	void E1_aRefusedQueryAssignedToALocalThatNothingReadsStopsTheRun() {
		assertBumpStops("self.x < 1", "declare v : Integer; v := self.f(7); self.x := self.x + 1");
	}

	@Test
	void E2_theStepOfARefusedCallNeverPasses() {
		assertBumpStops("self.x < 5", "declare v : Integer; v := self.f(7); self.x := self.x + 1");
	}

	@Test
	void E3_aRefusedQueryAssignedToALocalThatIsOverwrittenStopsTheRun() {
		assertBumpStops("self.x < 5", "declare v : Integer; v := self.f(7); v := 1; self.x := self.x + v");
	}

	@Test
	void E4_aRefusedQueryAssignedToALocalOfTheInitOperationStopsTheRun() {
		assertStopsWhereUseRefuses(CModel.of("self.x < 5").withSetup("declare v : Integer; v := self.f(7); self.x := 1"),
				"!new C('p')", "!p.setup()");
	}

	@Test
	void E5_anAcceptedQueryAssignedToALocalThatNothingReadsPasses() {
		Judged.of(CModel.of("self.x < 5").withBody("declare v : Integer; v := self.f(2); self.x := self.x + 1").text(),
				CModel.after("!p.bump()", "check", "!p.bump()", "check")).assertPassAsInUse();
	}

	@Test
	void E6_anUndefinedKeyOfAMapPairDoesNotHideItsValue() {
		CModel.of("Map{self.u |-> self.f(7)}.isUndefined()").judged().assertStopsWhereUseRejects(CModel.F_REFUSED, 14);
	}

	@Test
	void E7_aMapLiteralIsNotReadPastItsFirstUndefinedPair() {
		CModel.of("Map{1 |-> self.u, self.f(7) |-> 1}.isUndefined()").judged().assertPassAsInUse();
	}

	@Test
	void E8_theKeysOfSortedByAreReadBeforeItSorts() {
		CModel.of("Sequence{7}->sortedBy(e | self.f(e))->size() = 1").judged().assertStopsWhereUseRejects(CModel.F_REFUSED, 14);
	}

	@Test
	void E9_anUndefinedLeftOperandDoesNotDecideAFormulaWithOclIsEnabled() {
		PModel.of("label A: self.y := 1")
				.withAttributes("  u : Integer")
				.withOperations("""
						  g(n : Integer) : Boolean = n > 0
						    pre small: n < 3
						""")
				.withInvariant("((self.oclIsEnabled() and self.u > 0) and self.g(7)) or true")
				.stepped(0)
				.assertStopsWhereUseRejects("Error: tla: EVALUATION_ERROR P::g: precondition small failed", 14);
	}

	/** A call of the query f with this many calls nested around x. */
	private static String nested(int calls) {
		return "self.f(".repeat(calls) + "self.x" + ")".repeat(calls) + " < 9";
	}

	@Test
	void E10_theTextOfNestedCallsGrowsWithTheirNumberAndNotExponentially() throws IOException {
		Judged run = CModel.of(nested(8) + "\ncontext C inv Four: " + nested(4)).bumped();
		run.assertPassAsInUse();
		List<String> module = Files.readAllLines(run.cwd().resolve("out/M.tla"));
		int eight = module.stream().filter(l -> l.startsWith("Lt == ")).findFirst().orElseThrow().length();
		int four = module.stream().filter(l -> l.startsWith("Four == ")).findFirst().orElseThrow().length();
		assertTrue(eight < 3 * four, "Lt has " + eight + " characters with 8 nested calls and " + four + " with 4");
	}
}
