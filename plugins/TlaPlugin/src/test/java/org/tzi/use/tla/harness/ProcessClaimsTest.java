package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1 to C10 and C12 of the U6 spec (processes), through the real USE shell for the console output, the exit code and
 * the files, then TLC on the files the shell leaves, and through the plugin's pipeline for the projection of the reached
 * states on the PlusCal judge (resources/projections) and for the broken variants. C11 is every other test of the plugin.
 */
class ProcessClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	private static Optional<Mutation> mutation(String name) {
		return Optional.of(ClaimHarness.mutation(name));
	}

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(mutation(mutation)), id + " fails on " + mutation);
	}

	/** The mutant really edits the generated spec: a claim that fails on a mutant that changed nothing would prove nothing. */
	private static void assertMutantChangesTheSpec(String file, String mutation) {
		Optional<Mutation> mutant = mutation(mutation);
		GeneratedSpec base = StepRun.emit(ProcessClaims.lowered(file), Optional.empty()).orElseThrow(() -> new AssertionError("a stage refused " + file));
		GeneratedSpec broken = StepRun.emit(ProcessClaims.lowered(file), mutant).orElseThrow(() -> new AssertionError("a stage refused " + file + " with " + mutation));
		assertNotEquals(base.main().tla(), broken.main().tla(), mutation + " leaves the spec of " + file + " unchanged");
	}

	private static NoError noError(String file, Optional<Mutation> mutant) {
		TlcVerdict verdict = ProcessClaims.verdict(file, mutant);
		return assertInstanceOf(NoError.class, verdict, verdict.toString());
	}

	/** The shell checks the model: it prints no error line and leaves the spec and its cfg in out/. Returns the out folder. */
	private static Path assertShellChecks(String file, String module) throws IOException {
		Path cwd = Env.tempDir("u6-" + module);
		var run = UseShell.run(cwd, Optional.of(Env.model("b/" + file)), false, CHECK);
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
		assertTrue(Files.exists(cwd.resolve("out/" + module + ".tla")), run.transcript());
		assertTrue(Files.readString(cwd.resolve("out/" + module + ".cfg")).lines().anyMatch(l -> l.strip().equals("CHECK_DEADLOCK TRUE")), "the cfg checks deadlock");
		return cwd.resolve("out");
	}

	/** The shell stops with the given line, exit status {@code status} with -q, and leaves the spec and its cfg in out/. Returns the out folder. */
	private static Path assertShellStops(String file, String module, String line, int status) {
		Path cwd = Env.tempDir("u6-" + module);
		var run = UseShell.run(cwd, Optional.of(Env.model("b/" + file)), false, CHECK);
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(status, UseShell.exitCode(Env.tempDir("u6-q-" + module), Env.model("b/" + file), CHECK));
		assertTrue(Files.exists(cwd.resolve("out/" + module + ".tla")) && Files.exists(cwd.resolve("out/" + module + ".cfg")), run.transcript());
		return cwd.resolve("out");
	}

	/** The shell refuses the model with the given line, exit status 4 with -q, and leaves no file in out/. */
	private static void assertShellRefuses(String file, String line) throws IOException {
		Path cwd = Env.tempDir("u6-refuse");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/" + file)), false, "tla out");
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u6-refuse-q"), Env.model("b/" + file), "tla out"));
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			assertEquals(0, files.count());
		}
	}

	/** TLC with one worker on the module the shell left in out/: its output lines. */
	private static List<String> tlc(Path out, String module) throws IOException, InterruptedException {
		List<String> cmd = Env.java("-XX:+UseParallelGC", "-cp", Env.tlcJar().toString(), "tlc2.TLC", "-workers", "1", "-config", module + ".cfg",
				"-metadir", Env.tempDir("u6-meta").toString(), module);
		Process p = new ProcessBuilder(cmd).directory(out.toFile()).redirectErrorStream(true).start();
		String text = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
		if (!p.waitFor(180, TimeUnit.SECONDS)) {
			p.destroyForcibly();
			throw new AssertionError("TLC did not end in 180 seconds:\n" + text);
		}
		return text.lines().toList();
	}

	private static void assertTlc(List<String> output, String verdict, int distinct) {
		assertTrue(output.stream().anyMatch(l -> l.contains(verdict)), verdict + " in\n" + String.join("\n", output));
		assertTrue(output.stream().anyMatch(l -> l.contains(distinct + " distinct states found")), distinct + " distinct states in\n" + String.join("\n", output));
	}

	private static final String NO_ERROR = "Model checking completed. No error has been found.";

	@Test
	void C1_twoProcessesThatTakeALockWithAwaitReachTheJudgesSeventeenStates() throws Exception {
		Path out = assertShellChecks("u9a-locked.use", "Locked");
		assertTlc(tlc(out, "Locked"), NO_ERROR, 17);
		assertEquals(ProcessClaims.judge(ProcessClaims.LOCKED), ProcessClaims.rows(ProcessClaims.LOCKED, noError("u9a-locked.use", Optional.empty())));
		assertMutantChangesTheSpec("u9a-locked.use", "AwaitDropped");
		// Without the await both processes take the lock: the run is a verdict with more states, not a TLC failure.
		assertTrue(noError("u9a-locked.use", mutation("AwaitDropped")).distinct() > 17);
		assertClaimKillsItsMutant("b-51", "AwaitDropped");
	}

	@Test
	void C2_aGotoBackToTheFirstLabelOfAProcessReachesTheJudgesTenStates() throws Exception {
		Path out = assertShellChecks("u9a-goto.use", "Wx");
		assertTlc(tlc(out, "Wx"), NO_ERROR, 10);
		assertEquals(ProcessClaims.judge(ProcessClaims.GOTO), ProcessClaims.rows(ProcessClaims.GOTO, noError("u9a-goto.use", Optional.empty())));
		assertMutantChangesTheSpec("u9a-goto.use", "GotoEndsProcess");
		assertClaimKillsItsMutant("b-50", "GotoEndsProcess");
	}

	@Test
	void C3_aProcessBlockedAtAnAwaitIsADeadlockAndKeepsItsProgramCounter() throws Exception {
		Path out = assertShellStops("u9a-await.use", "Aw", "Error: tla: DEADLOCK after 1 steps", 11);
		assertTlc(tlc(out, "Aw"), "Deadlock reached", 2);
		TlcVerdict verdict = ProcessClaims.verdict("u9a-await.use", Optional.empty());
		Deadlock deadlock = assertInstanceOf(Deadlock.class, verdict, verdict.toString());
		assertEquals(ProcessClaims.judge(ProcessClaims.AWAIT), ProcessClaims.rows(ProcessClaims.AWAIT, deadlock.trace()));
		assertEquals("n=1 free=FALSE pc=W", ProcessClaims.row(ProcessClaims.AWAIT, deadlock.trace().get(deadlock.trace().size() - 1)));
		assertMutantChangesTheSpec("u9a-await.use", "AwaitIgnored");
		// Without the await the process runs past W: no deadlock, a run to the end.
		assertInstanceOf(NoError.class, ProcessClaims.verdict("u9a-await.use", mutation("AwaitIgnored")));
		assertClaimKillsItsMutant("b-52", "AwaitIgnored");
	}

	@Test
	void C4_aRaceBetweenTwoProcessesReachesTheJudgesThirteenStatesAndEndsWithoutADeadlock() throws Exception {
		Path out = assertShellChecks("u9a-race.use", "Race");
		assertTlc(tlc(out, "Race"), NO_ERROR, 13);
		assertEquals(ProcessClaims.judge(ProcessClaims.RACE), ProcessClaims.rows(ProcessClaims.RACE, noError("u9a-race.use", Optional.empty())));
		assertMutantChangesTheSpec("u9a-race.use", "TerminatingDropped");
		TlcVerdict stuck = ProcessClaims.verdict("u9a-race.use", mutation("TerminatingDropped"));
		assertInstanceOf(Deadlock.class, stuck, stuck.toString());
		assertClaimKillsItsMutant("b-24", "TerminatingDropped");
	}

	@Test
	void C5_aFairProcessIsWeaklyFairAndTheEventuallyPropertyHolds() throws Exception {
		Path out = assertShellChecks("u9a-loop-done.use", "Loop");
		assertTrue(Files.readString(out.resolve("Loop.cfg")).lines().anyMatch(l -> l.strip().equals("PROPERTY Eventually_Counter_allDone")));
		assertTrue(Files.readString(out.resolve("Loop.tla")).contains("(\\A r \\in {Inc_Pool[i] : i \\in 1..Len(Inc_Pool)} : WF_vars(Inc_run(r)))"));
		assertTlc(tlc(out, "Loop"), NO_ERROR, 25);
		assertMutantChangesTheSpec("u9a-loop-done.use", "ProcessFairnessDropped");
		TlcVerdict unfair = ProcessClaims.verdict("u9a-loop-done.use", mutation("ProcessFairnessDropped"));
		assertEquals(ProcessClaims.ALL_DONE, assertInstanceOf(PropertyViolated.class, unfair, unfair.toString()).name());
		assertClaimKillsItsMutant("b-18", "ProcessFairnessDropped");
	}

	@Test
	void C6_aProcessThatIsNotFairCanStopBeforeTheEventuallyPropertyHolds() throws Exception {
		Path out = assertShellStops("u9a-loop-done-unfair.use", "Loop", "Error: tla: PROPERTY_VIOLATED Eventually_Counter_allDone after 6 steps", 13);
		assertTrue(Files.readString(out.resolve("Loop.tla")).lines().anyMatch(l -> l.equals("Spec == Init /\\ [][Next]_vars")));
		List<String> tlc = tlc(out, "Loop");
		assertTlc(tlc, "Temporal property " + ProcessClaims.ALL_DONE + " was violated", 25);
		assertMutantChangesTheSpec("u9a-loop-done-unfair.use", "ProcessFairnessAdded");
		assertInstanceOf(NoError.class, ProcessClaims.verdict("u9a-loop-done-unfair.use", mutation("ProcessFairnessAdded")));
		assertClaimKillsItsMutant("b-17", "ProcessFairnessAdded");
	}

	@Test
	void C7_anAwaitThatDoesNotOpenAStepOfAProcessIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses("refuse-late-await.use", "Error: tla: AWAIT_NOT_FIRST Inc::run: an await that does not open its step "
				+ "(an await of a process must be the first statement of its step) is not supported.");
		// With the rule disabled the model is refused under another code: the claim cannot pass on the wrong rule.
		var other = ProcessClaims.refusals("refuse-late-await.use", Set.of(RefusalCode.AWAIT_NOT_FIRST));
		assertTrue(other.stream().anyMatch(r -> r.code() == RefusalCode.UNKNOWN_STATEMENT), other.toString());
		assertClaimKillsItsMutant("b-47", "DisableAwaitNotFirst");
	}

	@Test
	void C8_aStepThatCanCreateAnObjectOfAProcessClassIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses("refuse-spawn.use", "Error: tla: LATE_PROCESS_CREATION Counter::spawn: a step that can create an instance of the process class Inc "
				+ "(the process set is fixed in the initial state) is not supported.");
		// With the rule disabled generation goes on and writes the spawn.
		var spec = StepRun.emit(ProcessClaims.lowered("refuse-spawn.use"), mutation("DisableLateProcessCreation"));
		assertTrue(spec.isPresent(), "generation goes on without the rule");
		assertClaimKillsItsMutant("b-53", "DisableLateProcessCreation");
	}

	@Test
	void C9_aProcessInAModelWithNoInitOperationIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses("refuse-noinit.use", "Error: tla: PROCESS_WITHOUT_INIT Inc::run: a process operation in a model with no init operation "
				+ "(the process set is the instances of Inc in the initial state, so the model needs an init operation) is not supported.");
		// With the rule disabled generation goes on and writes an empty process set.
		assertTrue(StepRun.emit(ProcessClaims.lowered("refuse-noinit.use"), mutation("DisableProcessWithoutInit")).isPresent(), "generation goes on without the rule");
		assertClaimKillsItsMutant("b-54", "DisableProcessWithoutInit");
	}

	/** The unchanged model of the U4 and U5 era: the same 25 states, with no property. */
	@Test
	void C10_aFairProcessModelWithNoPropertyStillReachesTheJudgesTwentyFiveStates() throws Exception {
		Path out = assertShellChecks("u9a-loop.use", "Loop");
		assertTlc(tlc(out, "Loop"), NO_ERROR, 25);
		assertEquals(ProcessClaims.judge(ProcessClaims.LOOP), ProcessClaims.rows(ProcessClaims.LOOP, noError("u9a-loop.use", Optional.empty())));
	}

	@Test
	void C12_aPreconditionOnAProcessIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses("u9a-race-pre.use", "Error: tla: UNKNOWN_MODEL_ELEMENT Inc::run: a precondition or a parameter of the process operation Inc::run "
				+ "(no caller binds or checks them) is not lowered yet");
	}
}
