package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.UseShell;

/**
 * A variable that the generated spec does not bind must not turn into Undef in silence. Each claim runs USE's own check on
 * the state that the script of the model builds, then {@code tla -check} on the same model, and compares the two verdicts.
 */
class UnboundVariableTest {
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	/** The non-quiet run of {@code tla -check}, the exit status of the same run with -q, and the folder it ran in. */
	private record Checked(int exit, UseShell.Run run, Path cwd) {
		List<String> errors() {
			return run.matching("Error:");
		}

		List<String> violated() {
			return Judged.violated(run);
		}

		String module() throws IOException {
			return Files.readString(cwd.resolve("out/M.tla"));
		}

	}

	/** The slice entry of one element in the verdict file of the run in {@code cwd}. */
	@SuppressWarnings("unchecked")
	private static Map<String, Object> sliceEntry(Path cwd, String element) throws IOException {
		Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
		return ((List<Map<String, Object>>) verdict.get("slice")).stream().filter(e -> element.equals(e.get("element"))).findFirst()
				.orElseThrow(() -> new AssertionError(element + " is not in the slice: " + verdict));
	}

	private static String model(String name) {
		return Env.resource("unbound/" + name + ".use");
	}

	private static Path write(String text) throws IOException {
		Path file = Env.tempDir("unbound-model").resolve("m.use");
		Files.writeString(file, text);
		return file;
	}

	/** The invariants that USE's check rejects, at the last check of the model's script. */
	private static List<String> rejectedByUse(String name, String text) throws IOException {
		Path spec = write(text);
		var run = UseShell.run(spec.getParent(), Optional.of(spec), false, Env.resource("unbound/" + name + ".cmd").split("\n"));
		return Judged.rejected(run);
	}

	private static Checked tla(String text) throws IOException {
		Path spec = write(text);
		Path cwd = Env.tempDir("unbound");
		var run = UseShell.run(cwd, Optional.of(spec), false, CHECK);
		return new Checked(UseShell.exitCode(Env.tempDir("unbound-q"), spec, CHECK), run, cwd);
	}

	/** USE rejects exactly {@code invariant}, and the plugin reports it violated after {@code steps} steps. */
	private static Checked assertViolatedAsInUse(String name, String invariant, int steps) throws IOException {
		List<String> use = rejectedByUse(name, model(name));
		assertEquals(List.of(invariant), use, "USE's check on " + name);
		Checked plugin = tla(model(name));
		assertEquals(use, plugin.violated(), plugin.run().transcript());
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED " + invariant + " after " + steps + " steps"), plugin.errors(), plugin.run().transcript());
		assertEquals(12, plugin.exit(), plugin.run().transcript());
		return plugin;
	}

	@Test
	void V1_anInvariantWithOneNamedVariableRangesOverTheObjects() throws IOException {
		assertViolatedAsInUse("one", "Lt", 2);
	}

	@Test
	void V2_anInvariantWithTwoNamedVariablesRangesEachOverTheObjects() throws IOException {
		assertViolatedAsInUse("two", "Lt", 3);
	}

	@Test
	void V3_anInvariantWithThreeNamedVariablesBindsThemAll() throws IOException {
		assertViolatedAsInUse("three", "Lt", 2);
	}

	@Test
	void V4_twoVariablesMayBeTheSameObject() throws IOException {
		assertViolatedAsInUse("same", "Lt", 0);
	}

	@ParameterizedTest(name = "V5 {0}")
	@CsvSource({"one, a.x < 2, a.x < 3", "two, a.x + b.x < 3, a.x + b.x < 5", "three, a.x + b.x + c.x < 5, a.x + b.x + c.x < 7"})
	void V5_anInvariantThatHoldsInUsePasses(String name, String bound, String looser) throws IOException {
		String text = model(name).replace(bound, looser);
		assertTrue(text.contains(looser), text);
		List<String> use = rejectedByUse(name, text);
		assertEquals(List.of(), use, "USE's check on " + name);
		Checked plugin = tla(text);
		assertEquals(use, plugin.violated(), plugin.run().transcript());
		assertEquals(List.of(), plugin.errors(), plugin.run().transcript());
		assertEquals(0, plugin.exit(), plugin.run().transcript());
		assertEquals(1, plugin.run().matching(" distinct_states=9 ").size(), "state count\n" + plugin.run().transcript());
	}

	@Test
	void V6_aNamedInvariantNextToAnUnnamedOneLeavesSelfAsItIs() throws IOException {
		Checked plugin = assertViolatedAsInUse("mixed", "Un", 2);
		assertTrue(plugin.module().lines().anyMatch(l -> l.startsWith("Un == \\A self \\in C")), plugin.module());
	}

	@Test
	void V7_anUndefinedResultOverANamedVariableIsAViolation() throws IOException {
		assertViolatedAsInUse("undefres", "Lt", 1);
	}

	@ParameterizedTest(name = "V8 {0}")
	@CsvSource({"namedself", "bare", "shadow"})
	void V8_aVariableNamedSelfABareAttributeAndAnInnerVariableOfTheSameNameResolveAsInUse(String name) throws IOException {
		assertViolatedAsInUse(name, "Lt", 2);
	}

	@Test
	void V9_oclIsEnabledOnANamedVariableReadsThatObject() throws IOException {
		assertViolatedAsInUse("enabneg", "Lt", 0);
	}

	@ParameterizedTest(name = "V10 {0}")
	@CsvSource({"recnew3, 2", "procnew, 2", "proclocal2, 3"})
	void V10_theObjectThatNewCreatesIsStillThereAfterALabel(String name, int steps) throws IOException {
		assertViolatedAsInUse(name, "Lt", steps);
	}

	@ParameterizedTest(name = "V11 {0}")
	@CsvSource({"initself3", "initall2", "initquery2"})
	void V11_anInitThatReadsStateIsLeftOutAndSaid(String name) throws IOException {
		assertEquals(List.of("Lt"), rejectedByUse(name, model(name)), "USE's check on " + name);
		Checked plugin = tla(model(name));
		assertEquals(3, plugin.exit(), plugin.run().transcript());
		assertEquals(List.of("Error: tla: PARTIAL_PASS the run did not cover C::y,C::Lt"), plugin.errors(), plugin.run().transcript());
		Map<String, Object> attribute = sliceEntry(plugin.cwd(), "C::y");
		assertEquals("removed", attribute.get("status"), attribute.toString());
		assertEquals("INIT_READS_STATE", attribute.get("code"), attribute.toString());
		Map<String, Object> invariant = sliceEntry(plugin.cwd(), "C::Lt");
		assertEquals("removed", invariant.get("status"), invariant.toString());
		assertEquals("C::y", invariant.get("depends"), invariant.toString());
	}

	@Test
	void V11_anInitMadeOfLetsAndLiteralsStillPasses() throws IOException {
		List<String> use = rejectedByUse("initlet", model("initlet"));
		assertEquals(List.of(), use, "USE's check on initlet");
		Checked plugin = tla(model("initlet"));
		assertEquals(List.of(), plugin.errors(), plugin.run().transcript());
		assertEquals(0, plugin.exit(), plugin.run().transcript());
	}

	@Test
	void V12_aParameterOfTheInitOperationIsRefused() throws IOException {
		assertEquals(List.of("Lt"), rejectedByUse("setupparam", model("setupparam")), "USE's check on setupparam");
		Checked plugin = tla(model("setupparam"));
		assertTrue(plugin.errors().contains("Error: tla: UNKNOWN_MODEL_ELEMENT C::setup: a parameter of the init operation, which no caller binds: "
				+ "k of C::setup is not lowered yet"), plugin.run().transcript());
		assertEquals(4, plugin.exit(), plugin.run().transcript());
		assertFalse(Files.exists(plugin.cwd().resolve("out/M.tla")), plugin.run().transcript());
	}

	@Test
	void V14_aDeclaredVariableThatNothingAssignsIsUndefined() throws IOException {
		assertViolatedAsInUse("decl", "Lt", 2);
	}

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
