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
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.State;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1, C4 and C5 of the U8 spec (procedure calls in processes), through the real USE shell for the console output,
 * the exit code and the files, then TLC on the files the shell leaves, and through the plugin's pipeline for the
 * projection of the reached states on the PlusCal judges Proc.tla and Nest.tla (resources/judges) and for the broken
 * variants. The refusals C2, C3, C6 and C7 are ProcedureRefusalsTest, and C8 is every other test of the plugin.
 */
class ProcedureClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final String NO_ERROR = "Model checking completed. No error has been found.";

	private static Optional<Mutation> mutation(String name) {
		return Optional.of(ClaimHarness.mutation(name));
	}

	private static Optional<Mutation> change(Mutation mutation) {
		return Optional.of(mutation);
	}

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(mutation(mutation)), id + " fails on " + mutation);
	}

	/** The shell checks the model: no error line, exit code 0 with -q, the spec and its cfg in out/. Returns the out folder. */
	private static Path assertShellChecks(Path model, String module) throws IOException {
		Path cwd = Env.tempDir("u8-" + module);
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
		assertEquals(0, UseShell.exitCode(Env.tempDir("u8-q-" + module), model, CHECK));
		assertTrue(Files.exists(cwd.resolve("out/" + module + ".tla")) && Files.exists(cwd.resolve("out/" + module + ".cfg")), run.transcript());
		return cwd.resolve("out");
	}

	private static void assertTlc(List<String> output, int distinct) {
		assertTrue(output.stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", output));
		assertTrue(output.stream().anyMatch(l -> l.contains(distinct + " distinct states found")), distinct + " distinct states in\n" + String.join("\n", output));
	}

	/** The mutant really edits the generated spec: a claim that fails on a mutant that changed nothing would prove nothing. */
	private static void assertMutantChangesTheSpec(LoweredModel model, Mutation mutant) {
		GeneratedSpec base = StepRun.emit(model, Optional.empty()).orElseThrow(() -> new AssertionError("a stage refused the model"));
		GeneratedSpec broken = StepRun.emit(model, change(mutant)).orElseThrow(() -> new AssertionError("a stage refused the model with " + mutant));
		assertNotEquals(base.main().tla(), broken.main().tla(), mutant + " leaves the spec unchanged");
	}

	/** Whether the run of the mutant is the judge's: its count and every row. A TLC failure is no answer and fails with its message. */
	private static boolean reproducesTheJudge(ProcedureClaims.Scenario s, Mutation mutant) {
		TlcVerdict verdict = StepRun.checked(ProcedureClaims.lowered(s), change(mutant));
		return verdict instanceof NoError ok && ok.distinct() == s.distinct() && ProcedureClaims.generatedRows(s, ok).equals(ProcedureClaims.judgeRows(s));
	}

	@Test
	void C1_twoProcessesThatCallProceduresReachTheJudgesThirtyNineStatesRowForRow() throws Exception {
		Path out = assertShellChecks(Env.model("b/u9b-proc.use"), "Proc");
		assertTlc(ChoiceJudges.tlc(out, "Proc"), 39);
		assertTlc(ChoiceJudges.judge("Proc").output(), 39);
		ProcedureClaims.Scenario s = ProcedureClaims.PROC;
		LoweredModel lowered = ProcedureClaims.lowered(s);
		NoError ok = assertInstanceOf(NoError.class, StepRun.checked(lowered, Optional.empty()));
		Set<String> judged = ProcedureClaims.judgeRows(s);
		assertEquals(39, judged.size());
		assertEquals(judged, ProcedureClaims.generatedRows(s, ok));
		// Each procedure as one atomic step: no process runs inside a procedure, so the states differ from the judge's.
		Mutation merged = ClaimHarness.mutation("ProcedureStepsMerged");
		assertMutantChangesTheSpec(lowered, merged);
		assertFalse(reproducesTheJudge(s, merged));
		// A return that leaves the frame on the stack: the stacks grow, the states differ.
		Mutation noPop = ProcedureChanges.returnWithoutPop();
		assertMutantChangesTheSpec(lowered, noPop);
		assertFalse(reproducesTheJudge(s, noPop));
		assertClaimKillsItsMutant("b-55", "ProcedureStepsMerged");
	}

	@Test
	void C4_nestedCallsAReturnToTheLoopLabelAndAGotoAfterACallReachTheJudgesStatesRowForRow() throws Exception {
		Path model = ChoiceJudges.modelFile("models/nest.use");
		Path out = assertShellChecks(model, "Nest");
		assertTlc(ChoiceJudges.tlc(out, "Nest"), 196);
		assertTlc(ChoiceJudges.judge("Nest").output(), 196);
		ProcedureClaims.Scenario s = ProcedureClaims.NEST;
		LoweredModel lowered = ProcedureClaims.lowered(s);
		NoError ok = assertInstanceOf(NoError.class, StepRun.checked(lowered, Optional.empty()));
		assertEquals(196, ok.distinct());
		assertEquals(ProcedureClaims.judgeRows(s), ProcedureClaims.generatedRows(s, ok));
		// A return that keeps the callee's frame variables instead of restoring the caller's: the rows differ from the judge's.
		Mutation kept = ProcedureChanges.framesNotRestored();
		assertMutantChangesTheSpec(lowered, kept);
		assertFalse(reproducesTheJudge(s, kept));
		// A return that resumes at the end of the process instead of at the label after the call: the count differs.
		Mutation toEnd = ProcedureChanges.returnToEnd();
		assertMutantChangesTheSpec(lowered, toEnd);
		assertFalse(reproducesTheJudge(s, toEnd));
	}

	@Test
	void C5_aCallOnAnUndefinedReceiverIsADeadlockAtTheCallingLabelWithAnEmptyStack() throws Exception {
		Path model = ChoiceJudges.modelFile("models/undef-receiver.use");
		Path cwd = Env.tempDir("u8-undef");
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertEquals(List.of("Error: tla: DEADLOCK after 0 steps"), run.matching("Error: tla:"), run.transcript());
		assertEquals(11, UseShell.exitCode(Env.tempDir("u8-undef-q"), model, CHECK));
		LoweredModel lowered = ClaimModels.lowered(Env.resource("models/undef-receiver.use"), new NoConstants());
		TlcVerdict verdict = StepRun.checked(lowered, Optional.empty());
		List<State> trace = assertInstanceOf(Deadlock.class, verdict, verdict.toString()).trace();
		assertEquals(1, trace.size());
		State state = trace.get(0);
		assertTrue(state.values().get("P_run_pc").contains("\"S\""), state.values().get("P_run_pc"));
		assertTrue(state.values().get("P_run_stack").contains(":> <<>>"), state.values().get("P_run_stack"));
		// A call that does not guard its receiver enters the procedure: the run is no deadlock at step 0. The callee of the
		// mutant's model reads no field of its receiver, so that TLC evaluates the entered procedure with the receiver Undef.
		LoweredModel awaiting = ClaimModels.lowered(Env.resource("models/undef-receiver-await.use"), new NoConstants());
		TlcVerdict guarded = StepRun.checked(awaiting, Optional.empty());
		assertEquals(1, assertInstanceOf(Deadlock.class, guarded, guarded.toString()).trace().size());
		Mutation unguarded = ProcedureChanges.receiverUnguarded();
		assertMutantChangesTheSpec(awaiting, unguarded);
		TlcVerdict broken = StepRun.checked(awaiting, change(unguarded));
		assertInstanceOf(NoError.class, broken, broken.toString());
	}
}
