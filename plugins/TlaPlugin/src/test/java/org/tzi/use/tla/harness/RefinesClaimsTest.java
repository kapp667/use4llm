package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1, C2 and C4 of the U9 spec (refines atomic lowered to PROPERTY Refines), through the real USE shell for the
 * console output, the exit code and the files, then TLC on the files the shell leaves, on the hand-written TLA+ judges
 * LockedRight, LockedWrong and LockedSelf (resources/judges), and on USE's own side: the shell's {@code step p} refuses a
 * step that does not refine the atomic reading. The refusals C3 and C5 to C9 and the unchanged specs of C10 are
 * RefinesRefusalsTest.
 */
class RefinesClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final String NO_ERROR = "Model checking completed. No error has been found.";
	private static final String NOT_REFINING = "Error: Step of Inc1 does not refine atomic";

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	/** The mutant really edits the generated spec: a claim that fails on a mutant that changed nothing would prove nothing. */
	private static void assertMutantEditsTheSpec(LoweredModel model, Mutation mutant, boolean inAtomicModule) {
		GeneratedSpec base = StepRun.emit(model, Optional.empty()).orElseThrow(() -> new AssertionError("a stage refused the model"));
		GeneratedSpec broken = StepRun.emit(model, Optional.of(mutant)).orElseThrow(() -> new AssertionError("a stage refused the model with " + mutant));
		if (inAtomicModule) {
			assertNotEquals(base.atomic().orElseThrow().tla(), broken.atomic().orElseThrow().tla(), mutant + " leaves the atomic module unchanged");
		} else {
			assertNotEquals(base.main().tla(), broken.main().tla(), mutant + " leaves the main module unchanged");
		}
	}

	/** TLC on a hand-written judge: its module, the modules it extends or instantiates, and its cfg, from resources/judges. */
	private static List<String> judge(String judge, String... modules) {
		try {
			Path dir = Env.tempDir("judge-" + judge);
			for (String module : modules) {
				Files.writeString(dir.resolve(module + ".tla"), Env.resource("judges/" + module + ".tla"));
			}
			Files.writeString(dir.resolve(judge + ".tla"), Env.resource("judges/" + judge + ".tla"));
			Files.writeString(dir.resolve(judge + ".cfg"), Env.resource("judges/" + judge + ".cfg"));
			return ChoiceJudges.tlc(dir, judge);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** USE's side: for each of the first steps of Inc1 after setup, whether the shell refuses it as not refining the atomic reading. */
	private static List<Boolean> useRefusesSteps(Path model, int steps) {
		List<String> commands = new ArrayList<>(List.of("!create w : World", "!w.setup()"));
		for (int i = 0; i < steps; i++) {
			commands.add("step Inc1");
		}
		var run = UseShell.run(Env.tempDir("use-refines"), Optional.of(model), false, commands.toArray(String[]::new));
		List<Boolean> refused = new ArrayList<>();
		List<String> lines = run.lines();
		for (int i = 0; i + 1 < lines.size(); i++) {
			if (lines.get(i).matches("\\S+\\.cmd> step Inc1")) {
				refused.add(lines.get(i + 1).startsWith(NOT_REFINING));
			}
		}
		assertEquals(steps, refused.size(), run.transcript());
		return refused;
	}

	private static void assertTlcNoError(List<String> output, int distinct) {
		assertTrue(output.stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", output));
		assertTrue(output.stream().anyMatch(l -> l.contains(distinct + " distinct states found")), distinct + " distinct states in\n" + String.join("\n", output));
	}

	/** TLC reports the action property of the atomic module violated, with a trace of exactly these states (the line "State n:" of the last one). */
	private static void assertTlcViolates(List<String> output, int states) {
		String text = String.join("\n", output);
		assertTrue(text.contains("is violated"), text);
		assertTrue(text.contains("State " + states + ":"), text);
		assertFalse(text.contains("State " + (states + 1) + ":"), text);
	}

	/** The shell stops the check: one error line, exit status 13 with -q, the spec and its cfg in out/. Returns the out folder. */
	private static Path assertShellStops(Path model, String module, String line) {
		Path cwd = Env.tempDir("u9-" + module);
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(13, UseShell.exitCode(Env.tempDir("u9-q-" + module), model, CHECK));
		Path out = cwd.resolve("out");
		assertTrue(Files.exists(out.resolve(module + ".tla")) && Files.exists(out.resolve(module + "Atomic.tla")) && Files.exists(out.resolve(module + ".cfg")), run.transcript());
		return out;
	}

	private static List<String> lines(Path file) {
		try {
			return Files.readAllLines(file);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	@Test
	void C1_aMapThatHidesTheLockMakesTheLockedCounterRefineItsAtomicReadingWithSeventeenStates() throws IOException {
		Path model = ChoiceJudges.modelFile("models/u9c-locked.use");
		Path cwd = Env.tempDir("u9-locked");
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		assertEquals(0, UseShell.exitCode(Env.tempDir("u9-q-locked"), model, CHECK));
		Path out = cwd.resolve("out");
		for (String file : List.of("Locked.tla", "LockedAtomic.tla", "Locked.cfg")) {
			assertTrue(Files.exists(out.resolve(file)), file + " in out/\n" + run.transcript());
		}
		assertTrue(lines(out.resolve("Locked.cfg")).contains("PROPERTY Refines"), String.join("\n", lines(out.resolve("Locked.cfg"))));
		List<String> main = lines(out.resolve("Locked.tla"));
		assertTrue(main.contains("Abs == INSTANCE LockedAtomic WITH Counter_free <- [self \\in DOMAIN Counter_free |-> IF self \\in Counter THEN TRUE ELSE Counter_free[self]]"),
				String.join("\n", main));
		assertTrue(main.contains("Refines == Abs!Spec"), String.join("\n", main));
		// TLC on the generated files, then on the hand-written judge: the same verdict and the same count.
		assertTlcNoError(ChoiceJudges.tlc(out, "Locked"), 17);
		assertTlcNoError(judge("LockedRight", "Locked", "LockedAtomic"), 17);
		// USE's side: every step of the first process refines the atomic reading.
		assertEquals(List.of(false, false, false, false), useRefusesSteps(model, 4));
		// Without the map the lock is visible, and the plugin's spec is violated (b-9 shows the trace).
		assertMutantEditsTheSpec(RefinesClaims.lowered("u9c-locked.use"), ClaimHarness.mutation("RefinementMapDropped"), false);
		assertClaimKillsItsMutant("b-8", "RefinementMapDropped");
	}

	@Test
	void C2_aMapThatHidesNothingIsViolatedAtTheFirstAcquireWithAnExplicitError() {
		Path model = ChoiceJudges.modelFile("models/u9c-wrong.use");
		Path out = assertShellStops(model, "Wrong", "Error: tla: PROPERTY_VIOLATED Refines after 1 steps");
		List<String> instance = lines(out.resolve("Wrong.tla")).stream().filter(l -> l.startsWith("Abs ==")).toList();
		assertEquals(List.of("Abs == INSTANCE WrongAtomic"), instance);
		List<String> judged = judge("LockedWrong", "Locked", "LockedAtomic");
		assertTlcViolates(judged, 2);
		assertTrue(judged.stream().anyMatch(l -> l.startsWith("State 2: <Acq")), String.join("\n", judged));
		// USE refuses the same first acquire, and the step is undone.
		assertEquals(List.of(true), useRefusesSteps(model, 1));
		// An atomic module that allows every change is violated by no step.
		assertMutantEditsTheSpec(RefinesClaims.lowered("u9c-wrong.use"), ClaimHarness.mutation("AtomicAnyChange"), true);
		assertClaimKillsItsMutant("b-9", "AtomicAnyChange");
	}

	@Test
	void C4_aMapThatReadsTheCounterThroughSelfIsViolatedAfterThreeStepsAsUseRefusesTheThirdStep() {
		Path model = ChoiceJudges.modelFile("models/u9-self.use");
		Path out = assertShellStops(model, "SelfMap", "Error: tla: PROPERTY_VIOLATED Refines after 3 steps");
		assertTrue(lines(out.resolve("SelfMap.cfg")).contains("PROPERTY Refines"));
		List<String> output = judge("LockedSelf", "Locked", "LockedAtomic");
		assertTlcViolates(output, 4);
		assertTrue(output.stream().anyMatch(l -> l.startsWith("State 4: <Write")), String.join("\n", output));
		// USE accepts Acq and Read, which leave n at 0, and refuses Write, which sets n to 1 while the mapped lock stays true.
		assertEquals(List.of(false, false, true), useRefusesSteps(model, 3));
		// A map that ignores the counter it reads (the constant TRUE) hides the violation: the verdict depends on n.
		LoweredModel lowered = RefinesClaims.lowered("u9-self.use");
		Mutation constant = RefinesChanges.mapConstant();
		assertMutantEditsTheSpec(lowered, constant, false);
		TlcVerdict verdict = StepRun.checked(lowered, Optional.of(constant));
		assertInstanceOf(NoError.class, verdict, verdict.toString());
		// The plugin's own verdict is the judge's: violated at the same depth, with the trace of the judge.
		PropertyViolated violated = assertInstanceOf(PropertyViolated.class, StepRun.checked(lowered, Optional.empty()));
		assertEquals(java.util.List.of("Refines"), violated.names());
		assertEquals(4, violated.trace().size());
	}
}
