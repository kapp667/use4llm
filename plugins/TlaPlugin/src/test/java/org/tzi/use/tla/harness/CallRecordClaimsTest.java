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
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1 to C10 of the U5 spec (labelled bodies and await), through the plugin's pipeline for the verdicts and the
 * projections, and through the real USE shell for the console output and the files. C11 is every other test of the plugin.
 * The judge of each projection is the PlusCal probe of the spec, whose output sits in resources/projections.
 */
class CallRecordClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	private static Optional<Mutation> mutation(String name) {
		return Optional.of(ClaimHarness.mutation(name));
	}

	private static NoError noError(String file, Optional<Mutation> mutant) {
		TlcVerdict verdict = CallClaims.verdict(file, mutant);
		return assertInstanceOf(NoError.class, verdict, verdict.toString());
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
		Optional<Mutation> mutant = Optional.of(ClaimHarness.mutation(mutation));
		GeneratedSpec base = StepRun.emit(CallClaims.lowered(file, Optional.empty()), Optional.empty())
				.orElseThrow(() -> new AssertionError("a stage refused " + file));
		GeneratedSpec broken = StepRun.emit(CallClaims.lowered(file, mutant), mutant)
				.orElseThrow(() -> new AssertionError("a stage refused " + file + " with " + mutation));
		assertNotEquals(base.main().tla(), broken.main().tla(), mutation + " leaves the spec of " + file + " unchanged");
	}

	/** The shell writes the spec of the model into out/ and prints no error line. */
	private static void assertShellWritesSpec(String file, String module) {
		Path cwd = Env.tempDir("u5-" + module);
		var run = UseShell.run(cwd, Optional.of(Env.model("b/" + file)), false, "tla out");
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
		assertTrue(Files.exists(cwd.resolve("out/" + module + ".tla")), run.transcript());
		assertTrue(Files.exists(cwd.resolve("out/" + module + ".cfg")), run.transcript());
	}

	/** The shell refuses the model with the given line, exit status 4 with -q, and leaves no .tla or .cfg in out/. */
	private static void assertShellRefuses(String file, String line) throws IOException {
		Path cwd = Env.tempDir("u5-refuse");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/" + file)), false, "tla out");
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u5-refuse-q"), Env.model("b/" + file), "tla out"));
		try (var files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : java.util.stream.Stream.<Path>empty()) {
			assertEquals(0, files.count());
		}
	}

	@Test
	void C1_aLabelledWhileWithAnAwaitReachesTheJudgesThirteenStates() {
		assertShellWritesSpec("u8-loop.use", "LoopToy");
		assertEquals(CallClaims.judge("u8-loop.txt"), CallClaims.project(noError("u8-loop.use", Optional.empty()), "Buf", "n", "got", "puts", "started"));
		assertMutantChangesTheSpec("u8-loop.use", "AwaitAlwaysBlocks");
		assertClaimKillsItsMutant("b-43", "AwaitAlwaysBlocks");
	}

	@Test
	void C2_anAwaitInAnIfBranchReachesTheJudgesSixStates() {
		assertEquals(CallClaims.judge("u8-if.txt"), CallClaims.project(noError("u8-if.use", Optional.empty()), "Buf", "n", "log", "puts"));
		assertMutantChangesTheSpec("u8-if.use", "AwaitAlwaysBlocks");
		// The mutant's call starts again for ever. Its run is bounded and ends with a verdict that differs from the judge's.
		NoError blocked = noError("u8-if.use", mutation("AwaitAlwaysBlocks"));
		assertNotEquals(CallClaims.judge("u8-if.txt"), CallClaims.project(blocked, "Buf", "n", "log", "puts"));
		assertClaimKillsItsMutant("b-44", "AwaitAlwaysBlocks");
	}

	/** The one claim that kills a cut at a holding await: C1 and C2 project away the program counter. */
	@Test
	void C3_anAwaitThatHoldsAddsNoStepBoundaryBetweenTheWriteBeforeItAndTheRestOfTheCall() {
		GeneratedSpec spec = StepRun.emit(CallClaims.lowered("u8-busy.use", Optional.empty()), Optional.empty())
				.orElseThrow(() -> new AssertionError("a stage refused u8-busy.use"));
		assertTrue(spec.cfg().contains("INVARIANT idle"), spec.cfg());
		assertEquals(CallClaims.judge("u8-busy.txt"), CallClaims.project(noError("u8-busy.use", Optional.empty()), "B", "busy"));
		TlcVerdict cut = CallClaims.verdict("u8-busy.use", mutation("AwaitAlwaysCuts"));
		assertEquals("idle", assertInstanceOf(InvariantViolated.class, cut, cut.toString()).name());
		assertMutantChangesTheSpec("u8-busy.use", "AwaitAlwaysCuts");
		assertClaimKillsItsMutant("b-45", "AwaitAlwaysCuts");
	}

	@Test
	void C4_aGotoBackToTheOpeningLabelRunsTheLoopAgain() {
		assertEquals(CallClaims.judge("i193-entry.txt"), CallClaims.project(noError("i193-entry.use", Optional.empty()), "Counter", "n", "k"));
		assertMutantChangesTheSpec("i193-entry.use", "GotoDropped");
		assertClaimKillsItsMutant("b-38", "GotoDropped");
	}

	@Test
	void C5_aGotoThatSkipsAnAssignmentNeverReachesIt() {
		assertEquals(CallClaims.judge("u3b-goto-holds.txt"), CallClaims.project(noError("u3b-goto-holds.use", Optional.empty()), "Counter", "n"));
		assertMutantChangesTheSpec("u3b-goto-holds.use", "GotoDropped");
		assertClaimKillsItsMutant("b-48", "GotoDropped");
	}

	@Test
	void C6_anUnlabelledWhileThatHoldsAnAwaitIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses("refuse-while-await.use", "Error: tla: UNLABELLED_WHILE_AWAIT Buf::consume: a while that holds an await with no label "
				+ "(a while that holds an await must carry a label) is not supported.");
		assertClaimKillsItsMutant("b-39", "DisableUnlabelledWhileAwait");
	}

	@Test
	void C7_anAwaitInANestedBlockIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses("u8-block.use", "Error: tla: AWAIT_IN_NESTED_BLOCK Buf::blockwait: an await inside a nested begin ... end block is not supported.");
		assertClaimKillsItsMutant("b-46", "DisableAwaitInNestedBlock");
	}

	@Test
	void C8_theRacyTransferIsCaughtByTheShellAndByTlcOnTheFilesItLeaves() {
		Path cwd = Env.tempDir("u5-racy");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/g1-racy.use")), false, CHECK);
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED total after 7 steps"), run.matching("Error: tla:"), run.transcript());
		assertEquals(12, UseShell.exitCode(Env.tempDir("u5-racy-q"), Env.model("b/g1-racy.use"), CHECK));
		assertTrue(Files.exists(cwd.resolve("out/Racy.tla")) && Files.exists(cwd.resolve("out/Racy.cfg")), run.transcript());
		TlcVerdict verdict = CallClaims.verdict("g1-racy.use", Optional.empty());
		assertEquals("total", assertInstanceOf(InvariantViolated.class, verdict, verdict.toString()).name());
		assertMutantChangesTheSpec("g1-racy.use", "LabelsDropped");
		assertClaimKillsItsMutant("b-20", "LabelsDropped");
	}

	@Test
	void C9_theLockedTransferHoldsItsInvariantsAndItsLeadsToUnderWeakFairness() {
		assertShellWritesSpec("g1-locked.use", "Locked");
		GeneratedSpec spec = StepRun.emit(CallClaims.lowered("g1-locked.use", Optional.empty()), Optional.empty())
				.orElseThrow(() -> new AssertionError("a stage refused g1-locked.use"));
		List<String> cfg = spec.cfg().lines().map(String::strip).toList();
		assertTrue(cfg.containsAll(List.of("INVARIANT total", "INVARIANT atMostOne", "PROPERTY LeadsTo_Bank_busy_idle")), spec.cfg());
		NoError ok = noError("g1-locked.use", Optional.empty());
		assertEquals(156, ok.distinct());
		assertEquals(CallClaims.judge("g1-locked.txt"), CallClaims.callers(ok));
		assertMutantChangesTheSpec("g1-locked.use", "WeakFairnessDropped");
		assertClaimKillsItsMutant("b-19", "WeakFairnessDropped");
	}

	@Test
	void C9_withoutWeakFairnessTheLeadsToIsViolated() throws IOException {
		Path cwd = Env.tempDir("u5-unfair");
		Path model = cwd.resolve("g1-unfair.use");
		Files.writeString(model, CallClaims.text("g1-locked.use", mutation("WeakFairnessDropped")));
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertEquals(List.of("Error: tla: PROPERTY_VIOLATED LeadsTo_Bank_busy_idle after 4 steps"), run.matching("Error: tla:"), run.transcript());
		assertEquals(13, UseShell.exitCode(Env.tempDir("u5-unfair-q"), model, CHECK));
		TlcVerdict verdict = CallClaims.verdict("g1-locked.use", mutation("WeakFairnessDropped"));
		assertEquals("LeadsTo_Bank_busy_idle", assertInstanceOf(PropertyViolated.class, verdict, verdict.toString()).name());
	}
}
