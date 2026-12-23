package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.tzi.use.tla.harness.UnboundModels.CHECK;
import static org.tzi.use.tla.harness.UnboundModels.model;
import static org.tzi.use.tla.harness.UnboundModels.sliceEntry;
import static org.tzi.use.tla.harness.UnboundModels.write;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.UseShell;

/**
 * An invariant over two context variables reads in the generated spec the objects that it reads in USE. Each claim runs
 * USE's own check on each state that the script of the model reaches, and {@code tla -check} in the same run.
 */
class TwoVariableInvariantTest {
	/** What USE's check rejects at each check of a run, in order. A model's script checks each state that it reaches. */
	private static List<List<String>> rejectedAtEachCheck(UseShell.Run run) {
		List<String> lines = run.lines();
		int[] starts = IntStream.range(0, lines.size()).filter(i -> lines.get(i).startsWith("checking invariants")).toArray();
		return IntStream.range(0, starts.length)
				.mapToObj(i -> Judged.rejected(new UseShell.Run(0, lines.subList(starts[i], i + 1 < starts.length ? starts[i + 1] : lines.size()))))
				.toList();
	}

	/** One run that walks the states with USE's check and then runs {@code tla -check} on the same model. */
	private static Judged judged(String name, String text) {
		return Judged.of(text, Env.resource("unbound/" + name + ".cmd").split("\n"));
	}

	/**
	 * USE accepts every state of the script but the last and rejects {@code rejected} there. The plugin reports the first of
	 * them after as many steps as the script takes to that state.
	 */
	private static void assertViolatedAtTheLastCheck(Judged plugin, List<String> rejected) {
		List<List<String>> use = rejectedAtEachCheck(plugin.run());
		int steps = use.size() - 1;
		assertEquals(IntStream.rangeClosed(0, steps).mapToObj(i -> i < steps ? List.<String>of() : rejected).toList(), use,
				"USE's check\n" + plugin.run().transcript());
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED " + rejected.get(0) + " after " + steps + " steps"), plugin.run().matching("Error:"),
				plugin.run().transcript());
	}

	private static void assertViolatedAsInUseInOneRun(String name, List<String> rejected) throws IOException {
		assertViolatedAtTheLastCheck(judged(name, model(name)), rejected);
		assertEquals(12, UseShell.exitCode(Env.tempDir("unbound-q"), write(model(name)), CHECK), name);
	}

	/** One run for the invariants that hold: each of V16, V19, V20 and V22 reads its own invariant out of it. */
	private static Judged holding;
	private static int holdingExit;

	private static synchronized void assertHoldsAsInUse(String invariant) throws IOException {
		if (holding == null) {
			holdingExit = UseShell.exitCode(Env.tempDir("unbound-q"), write(model("holds")), CHECK);
			holding = judged("holds", model("holds"));
		}
		String transcript = holding.run().transcript();
		assertEquals(4, holding.run().matching("::" + invariant + "': OK.").size(), "USE's check in each of the four states\n" + transcript);
		holding.assertPassAsInUse();
		assertEquals(1, holding.run().matching(" distinct_states=6 ").size(), "state count\n" + transcript);
		assertEquals(0, holdingExit, transcript);
	}

	@Test
	void V15_twoVariablesEachReadTheirOwnOclIsEnabled() throws IOException {
		assertViolatedAsInUseInOneRun("two-enabled", List.of("OneEnabled"));
	}

	@Test
	void V16_twoVariablesWithOclIsEnabledThatHoldPass() throws IOException {
		assertHoldsAsInUse("OneEnabled");
	}

	@Test
	void V17_anIteratorOverOclIsEnabledNextToANamedVariableMayHideIt() throws IOException {
		assertViolatedAsInUseInOneRun("enabled-shadow", List.of("OtherEnabled", "Shadow"));
		// TLC stops at the first invariant it finds broken, so the one with the hiding iterator also runs alone.
		String alone = model("enabled-shadow").replaceAll("(?m)^context p : P inv OtherEnabled:.*\n", "");
		assertViolatedAtTheLastCheck(judged("enabled-shadow", alone), List.of("Shadow"));
	}

	@Test
	void V18_twoVariablesThatReadAnAttributeWithNoValueAreAViolation() throws IOException {
		assertViolatedAsInUseInOneRun("undef-two", List.of("Lt"));
	}

	@Test
	void V19_aTestForTheUndefinedValueOverTwoVariablesPasses() throws IOException {
		assertHoldsAsInUse("Lt");
	}

	@Test
	void V20_variablesOverAClassWithNoObjectHoldWhateverTheBody() throws IOException {
		assertHoldsAsInUse("Never");
	}

	@Test
	void V21_variablesRangeOverAnObjectThatALaterStepCreates() throws IOException {
		assertViolatedAsInUseInOneRun("created-later", List.of("Alone"));
	}

	@Test
	void V22_variablesOverObjectsThatLaterStepsCreatePassWhenTheyHold() throws IOException {
		assertHoldsAsInUse("Alone");
	}

	@Test
	void V23_theSliceRemovesOnlyTheNamedInvariantThatReadsAReal() throws IOException {
		Judged plugin = judged("slice-two", model("slice-two"));
		assertEquals(List.of(List.of("Reads")), rejectedAtEachCheck(plugin.run()), "USE's check\n" + plugin.run().transcript());
		assertEquals(List.of("Error: tla: PARTIAL_PASS the run did not cover C::y,C::Reads"), plugin.run().matching("Error:"),
				plugin.run().transcript());
		assertEquals(3, UseShell.exitCode(Env.tempDir("unbound-q"), write(model("slice-two")), CHECK), plugin.run().transcript());
		Map<String, Object> reads = sliceEntry(plugin.cwd(), "C::Reads");
		assertEquals("removed", reads.get("status"), reads.toString());
		assertEquals("C::y", reads.get("depends"), reads.toString());
		Map<String, Object> keeps = sliceEntry(plugin.cwd(), "C::Keeps");
		assertEquals("translated", keeps.get("status"), keeps.toString());
	}

	@Test
	void V24_twoVariablesOverAnOperationRunByACallRecordAreReadBetweenCalls() throws IOException {
		assertViolatedAsInUseInOneRun("quiescent-two", List.of("Lt"));
	}
}
