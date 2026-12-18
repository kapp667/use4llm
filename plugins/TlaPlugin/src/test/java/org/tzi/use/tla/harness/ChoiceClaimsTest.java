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
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1, C2, C10 and C11 of the U7 spec (any, either and with), through the real USE shell for the console output, the
 * exit code and the files, then TLC on the files the shell leaves, and through the plugin's pipeline for the projection of the
 * reached states on the hand-written judges (resources/judges) and on USE's own states. C3 to C9 are ChoiceRefusalsTest.
 */
class ChoiceClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final String NO_ERROR = "Model checking completed. No error has been found.";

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

	/** The shell checks the model: no error line, the spec and its cfg in out/, deadlock checking on. Returns the out folder. */
	private static Path assertShellChecks(Path model, String module) throws IOException {
		Path cwd = Env.tempDir("u7-" + module);
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertTrue(run.matching("Error:").isEmpty(), run.transcript());
		assertTrue(Files.exists(cwd.resolve("out/" + module + ".tla")), run.transcript());
		assertTrue(Files.readString(cwd.resolve("out/" + module + ".cfg")).lines().anyMatch(l -> l.strip().equals("CHECK_DEADLOCK TRUE")), "the cfg checks deadlock");
		return cwd.resolve("out");
	}

	private static void assertTlc(List<String> output, int distinct) {
		assertTrue(output.stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", output));
		assertTrue(output.stream().anyMatch(l -> l.contains(distinct + " distinct states found")), distinct + " distinct states in\n" + String.join("\n", output));
	}

	private static NoError noError(LoweredModel model, Optional<Mutation> mutant) {
		TlcVerdict verdict = StepRun.checked(model, mutant);
		return assertInstanceOf(NoError.class, verdict, verdict.toString());
	}

	private static java.util.Collection<org.tzi.use.tla.api.State> states(NoError ok) {
		return ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values();
	}

	/** The mutant really edits the spec: a claim that fails on a mutant that changed nothing would prove nothing. */
	private static void assertMutantChangesTheSpec(LoweredModel model, String mutation) {
		GeneratedSpec base = StepRun.emit(model, Optional.empty()).orElseThrow(() -> new AssertionError("a stage refused the model"));
		GeneratedSpec broken = StepRun.emit(model, mutation(mutation)).orElseThrow(() -> new AssertionError("a stage refused the model with " + mutation));
		assertNotEquals(base.main().tla(), broken.main().tla(), mutation + " leaves the spec unchanged");
	}

	@Test
	void C1_anyOnASetReachesTheJudgesEightStatesWithDeadlockCheckingOn() throws Exception {
		Path out = assertShellChecks(Env.model("a/pick.use"), "Pick");
		assertEquals(7, Files.readString(out.resolve("Pick.cfg")).lines().filter(l -> l.strip().startsWith("INVARIANT ")).count(), "the 7 invariants of pick.use");
		assertTlc(ChoiceJudges.tlc(out, "Pick"), ChoiceClaims.PICK_STATES);
		ChoiceJudges.Judged judge = ChoiceJudges.judge("Pick");
		assertTlc(judge.output(), ChoiceClaims.PICK_STATES);
		assertEquals(ChoiceJudges.pickRows(judge), ChoiceJudges.generatedPickRows(states(noError(ChoiceClaims.pickModel(), Optional.empty()))));
		// An any with no match that gives 0 instead of Undef breaks the invariant emptyMatch in the initial state.
		assertMutantChangesTheSpec(ChoiceClaims.pickModel(), "AnyOfZero");
		TlcVerdict broken = StepRun.checked(ChoiceClaims.pickModel(), mutation("AnyOfZero"));
		assertTrue(assertInstanceOf(InvariantViolated.class, broken, broken.toString()).name().endsWith("emptyMatch"), broken.toString());
		assertClaimKillsItsMutant("a-14", "AnyOfZero");
	}

	@Test
	void C2_anEitherAndAWithInTwoProcessStepsReachTheSevenFullStatesOfTheJudgeAndOfUse() throws Exception {
		Path model = Env.model("b/u4a-choice.use");
		Path out = assertShellChecks(model, "Choice");
		assertTlc(ChoiceJudges.tlc(out, "Choice"), ChoiceClaims.CHOICE_STATES);
		ChoiceJudges.Judged judge = ChoiceJudges.judge("ChoiceJudge");
		assertTlc(judge.output(), ChoiceClaims.CHOICE_STATES);
		Set<String> judged = ChoiceJudges.choiceRows(judge);
		assertEquals(7, judged.size());
		assertEquals(judged, ChoiceJudges.generatedChoiceRows(states(noError(ProcessClaims.lowered("u4a-choice.use"), Optional.empty()))));
		assertEquals(judged, ChoiceJudges.useRows(model), "the states that USE reaches by step");
		// An either that takes its first branch only leaves both workers blocked at the await: a deadlock in the first state.
		assertMutantChangesTheSpec(ProcessClaims.lowered("u4a-choice.use"), "EitherFirstBranchOnly");
		TlcVerdict broken = StepRun.checked(ProcessClaims.lowered("u4a-choice.use"), mutation("EitherFirstBranchOnly"));
		assertEquals(1, assertInstanceOf(Deadlock.class, broken, broken.toString()).trace().size());
		assertClaimKillsItsMutant("n-2", "EitherFirstBranchOnly");
	}

	/** The several-match message names the expression, and TLC's failed Assert is a console error, not a verdict. */
	@Test
	void C10_anyWithSeveralMatchesFailsWithAnExplicitMessage() {
		Path model = ChoiceJudges.modelFile("models/any-three-matches.use");
		String line = "Error: tla: EVALUATION_ERROR Worker::run: self.p.free->including(3)->any(y : Integer | (y > 0)) has several matches";
		var run = UseShell.run(Env.tempDir("u7-any"), Optional.of(model), false, CHECK);
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(14, UseShell.exitCode(Env.tempDir("u7-any-q"), model, CHECK));
		LoweredModel lowered = ClaimModels.lowered(Env.resource("models/any-three-matches.use"), new NoConstants());
		TlcVerdict verdict = StepRun.checked(lowered, Optional.empty());
		assertInstanceOf(EvaluationError.class, verdict, verdict.toString());
		// An AnyOf that takes one of several matches hides the error: TLC finds no error.
		assertNotEquals(StepRun.emit(lowered, Optional.empty()).orElseThrow().main().tla(),
				StepRun.emit(lowered, Optional.of(ChoiceChanges.anyOfChoosesAmongSeveral())).orElseThrow().main().tla());
		assertInstanceOf(NoError.class, StepRun.checked(lowered, Optional.of(ChoiceChanges.anyOfChoosesAmongSeveral())));
	}

	@Test
	void C11_aWithInAnEitherBranchThatOpensWithAnAwaitReachesTheStatesOfTheJudgeAndOfUse() throws Exception {
		Path model = ChoiceJudges.modelFile("models/nested-with-in-either.use");
		Path out = assertShellChecks(model, "Choice");
		LoweredModel lowered = ClaimModels.lowered(Env.resource("models/nested-with-in-either.use"), new NoConstants());
		ChoiceJudges.Judged judge = ChoiceJudges.judge("NestedJudge");
		assertTrue(judge.output().stream().anyMatch(l -> l.contains(NO_ERROR)), String.join("\n", judge.output()));
		Set<String> judged = ChoiceJudges.choiceRows(judge);
		NoError ok = noError(lowered, Optional.empty());
		assertEquals(judged.size(), ok.distinct());
		assertEquals(judged, ChoiceJudges.generatedChoiceRows(states(ok)));
		assertEquals(judged, ChoiceJudges.useRows(model), "the states that USE reaches by step");
		assertTlc(ChoiceJudges.tlc(out, "Choice"), judged.size());
		// A branch that opens without its await runs while x is 0: the run reaches states that the judge and USE do not.
		assertNotEquals(StepRun.emit(lowered, Optional.empty()).orElseThrow().main().tla(),
				StepRun.emit(lowered, Optional.of(ChoiceChanges.branchAwaitDropped())).orElseThrow().main().tla());
		TlcVerdict broken = StepRun.checked(lowered, Optional.of(ChoiceChanges.branchAwaitDropped()));
		boolean sameStates = broken instanceof NoError b && ChoiceJudges.generatedChoiceRows(states(b)).equals(judged);
		assertFalse(sameStates, broken.toString());
	}
}
