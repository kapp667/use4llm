package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims a-9 to a-20 of the U12 spec, #220 and 2.21, and the limits at the empty input, the limit and the limit plus one. Each
 * claim runs the real shell, TLC on the generated spec, USE's own check or evaluator and the hand-written judge, and its broken
 * variant must fail it.
 */
class CollectionClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final String JUDGE_CFG = "INIT Init\nNEXT Next\n";
	private static final String STATE_JUDGE_CFG = JUDGE_CFG + "INVARIANT Inv\nCHECK_DEADLOCK FALSE\n";
	private static final String NO_ERROR = "Model checking completed. No error has been found.";

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	private static String text(String model) {
		return ClaimModels.handoverText(model);
	}

	/** The lines of USE's check ("checked N invariants in ..., M failures.") for the commands, run on the handover model. */
	private static List<String> useChecks(String model, String... commands) {
		UseShell.Run run = UseShell.run(Env.tempDir("u12-use"), Optional.of(Env.model(model)), false, commands);
		return run.lines().stream().filter(l -> l.startsWith("checked ") && l.contains(" invariant")).toList();
	}

	private static void assertUseChecks(int invariants, int runs, List<String> lines) {
		assertEquals(runs, lines.size(), String.join("\n", lines));
		lines.forEach(l -> assertTrue(l.startsWith("checked " + invariants + " invariant") && l.endsWith(", 0 failures."), l));
	}

	/** The shell writes the spec of the model and TLC finds no violated invariant: no Error line. */
	private static void assertShellFindsNoError(String model) {
		UseShell.Run run = UseShell.run(Env.tempDir("u12-shell"), Optional.of(Env.model(model)), false, CHECK);
		assertEquals(List.of(), run.matching("Error:"), run.transcript());
	}

	/** TLC on the plugin's spec: no error and the claim's number of states, and a violated invariant once it is negated. */
	private static void assertVerdicts(String model, int states, String invariant) {
		TlcVerdict verdict = StepRun.checked(ClaimModels.lowered(text(model), new NoConstants()), Optional.empty());
		assertTrue(verdict instanceof NoError ok && ok.distinct() == states, model + ": " + verdict);
		TlcVerdict violated = StepRun.checked(ClaimModels.lowered(CollectionChanges.negated(model, invariant), new NoConstants()), Optional.empty());
		assertTrue(violated instanceof InvariantViolated v && v.name().equals(invariant), invariant + " negated: " + violated);
	}

	private static void assertJudgeHolds(String module, String cfg) {
		List<String> output = CollectionClaims.judge(module, cfg);
		assertTrue(output.contains(NO_ERROR), String.join("\n", output));
	}

	@Test
	void a9_subSequenceUnionAndSortedByAgreeWithUseAndTheSequenceJudge() {
		assertUseChecks(15, 1, useChecks("a/s1.use", "!create c : C", "check"));
		assertJudgeHolds("SeqJudge", JUDGE_CFG);
		assertShellFindsNoError("a/s1.use");
		assertVerdicts("a/s1.use", 2, "beyondEnd");
		assertClaimKillsItsMutant("a-9", "SubSeqPastEnd");
	}

	@Test
	void a10_tuplesAreRecordsAndProductIsTheSetOfPairs() {
		assertUseChecks(17, 3, useChecks("a/s2.use", "!create c : C", "check", "!c.inc()", "check", "!c.inc()", "check"));
		List<String> judge = CollectionClaims.judge("RecordJudge", STATE_JUDGE_CFG);
		assertTrue(judge.contains(NO_ERROR) && judge.stream().anyMatch(l -> l.contains("3 distinct states found")), String.join("\n", judge));
		assertShellFindsNoError("a/s2.use");
		assertVerdicts("a/s2.use", 4, "productHas");
		assertClaimKillsItsMutant("a-10", "ProductSwapped");
	}

	@Test
	void a11_flattenPowAndBagsAgreeWithUseAndTheBagJudge() {
		assertUseChecks(27, 3, useChecks("a/s3.use", "!create c : C", "check", "!c.inc()", "check", "!c.inc()", "check"));
		assertJudgeHolds("FlattenPowBagJudge", STATE_JUDGE_CFG);
		assertShellFindsNoError("a/s3.use");
		assertVerdicts("a/s3.use", 4, "bagUnion");
		assertClaimKillsItsMutant("a-11", "BagUnionAsSet");
	}

	@Test
	void a12_powersetIsSubsetAndTheLimitOfSixteenElementsHolds() {
		assertUseChecks(16, 1, useChecks("a/powerset.use", "!create c : C", "check"));
		assertJudgeHolds("PowersetJudge", JUDGE_CFG);
		assertShellFindsNoError("a/powerset.use");
		assertVerdicts("a/powerset.use", 2, "sizeEmpty");
		assertClaimKillsItsMutant("a-12", "PowersetDropsEmpty");
	}

	/** The files of out/ that the plugin wrote: the spec and the cfg. */
	private static List<String> specFiles(Path out) throws IOException {
		try (Stream<Path> files = Files.list(out)) {
			return files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".tla") || n.endsWith(".cfg")).sorted().toList();
		}
	}

	/** The one Error line of the shell on a model that TLC stops with an assertion, the exit code under -q, and the files kept in out/. */
	private static void assertShellStopsWith(String model, String module, String message) throws IOException {
		Path cwd = Env.tempDir("u12-limit");
		UseShell.Run run = UseShell.run(cwd, Optional.of(Env.model(model)), false, CHECK);
		assertEquals(List.of("Error: tla: EVALUATION_ERROR " + message), run.matching("Error:"), run.transcript());
		assertEquals(14, UseShell.exitCode(Env.tempDir("u12-limit-q"), Env.model(model), CHECK), run.transcript());
		assertEquals(List.of(module + ".cfg", module + ".tla"), specFiles(cwd.resolve("out")), "out/ keeps the spec and the cfg, as after any TLC verdict");
	}

	@Test
	void a13_powersetOfSeventeenElementsStopsTlcWithUsesLimitMessage() throws IOException {
		List<String> use = UseShell.run(Env.tempDir("u12-use"), Optional.of(Env.model("a/powerset-limit.use")), false,
				"!create c : C", "check -v", "? Set{1..17}->powerset()->size()").lines();
		assertTrue(use.contains("checking invariant (1) `C::big': N/A"), String.join("\n", use));
		assertTrue(use.contains("-> Could not evaluate. " + CollectionClaims.POWERSET_MESSAGE), String.join("\n", use));
		assertShellStopsWith("a/powerset-limit.use", "U1Limit", CollectionClaims.POWERSET_MESSAGE);
		assertClaimKillsItsMutant("a-13", "PowersetUnguarded");
	}

	@Test
	void a15_aMapAttributeIsAFunctionWithTwelveValuesOfPc() throws IOException {
		assertUseChecks(5, 2, useChecks("a/map.use", "!create s : Sys", "!s.setup()", "check", "!s.step(2, 'z')", "check"));
		List<String> judge = CollectionClaims.judgeWithItsCfg("MapAttr");
		assertTrue(judge.contains(NO_ERROR) && judge.stream().anyMatch(l -> l.contains("12 distinct states found")), String.join("\n", judge));
		assertShellFindsNoError("a/map.use");
		Path cwd = Env.tempDir("u12-map");
		var run = UseShell.run(cwd, Optional.of(Env.model("a/map.use")), false, "tla out");
		assertEquals(List.of(), run.matching("Error:"), run.transcript());
		String tla = Files.readString(cwd.resolve("out/MapAttr.tla"));
		assertTrue(tla.contains("Sys_pc") && tla.contains("Sys_1"), "the variables are Sys, fixed at {Sys_1}, and Sys_pc:\n" + tla);
		assertVerdicts("a/map.use", 12, "literal");
		assertClaimKillsItsMutant("a-15", "PutDropsOldKeys");
	}

	@Test
	void a16_getOnAMissingKeyIsUndefinedAndTlcDoesNotStop() {
		var use = UseShell.run(Env.tempDir("u12-get"), Optional.of(Env.model("a/map.use")), false,
				"!create s : Sys", "!s.setup()", "? s.pc->get(3).isUndefined()");
		assertTrue(use.lines().contains("-> true : Boolean"), use.transcript());
		List<String> judge = CollectionClaims.judge("GetMissing", "");
		assertFalse(judge.contains(NO_ERROR), "a bare f[x] outside DOMAIN f stops TLC:\n" + String.join("\n", judge));
		assertTrue(judge.stream().anyMatch(l -> l.contains("which is not in the domain of the function")), String.join("\n", judge));
		assertVerdicts("a/map.use", 12, "missing");
		assertClaimKillsItsMutant("a-16", "GetMissingDefined");
	}

	@Test
	void a18_theFunctionSetHasFourMapsAndFirstAFailsAfterOneStep() {
		UseShell.Run use = UseShell.run(Env.tempDir("u12-fs-use"), Optional.of(Env.model("a/funset.use")), false,
				"!create s : Sys", "!s.setup()", "check", "!s.step(1, 'b')", "check");
		assertEquals(1, use.matching("`Sys::firstA': FAILED").size(), use.transcript());
		assertEquals(1, use.matching("checked 3 invariants").stream().filter(l -> l.endsWith(", 1 failure.")).count(), use.transcript());
		List<String> judge = CollectionClaims.judgeWithItsCfg("FunSet");
		assertTrue(judge.contains(NO_ERROR) && judge.stream().anyMatch(l -> l.contains("4 distinct states found")), String.join("\n", judge));
		UseShell.Run run = UseShell.run(Env.tempDir("u12-fs"), Optional.of(Env.model("a/funset.use")), false, CHECK);
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED firstA after 1 steps"), run.matching("Error:"), run.transcript());
		assertClaimKillsItsMutant("a-18", "FunSetMissesOne");
	}

	@Test
	void a19_aFunctionSetOverASetWithAnUndefinedElementIsUndefined() {
		assertUseChecks(1, 1, useChecks("a/funundef.use", "!create c : C", "check"));
		assertShellFindsNoError("a/funundef.use");
		assertVerdicts("a/funundef.use", 2, "funUndef");
		assertClaimKillsItsMutant("a-19", "FunUndefKept");
	}

	@Test
	void a20_functionsPastSixtyFiveThousandMapsStopsTlcWithUsesLimitMessage() throws IOException {
		List<String> use = UseShell.run(Env.tempDir("u12-use"), Optional.of(Env.model("a/funbig.use")), false,
				"!create c : C", "check -v", "? Set{1, 2}->functions(Set{1..257})->size()").lines();
		assertTrue(use.contains("checking invariant (1) `C::funBig': N/A"), String.join("\n", use));
		assertTrue(use.contains("-> Could not evaluate. " + CollectionClaims.FUNCTIONS_MESSAGE), String.join("\n", use));
		assertShellStopsWith("a/funbig.use", "FunBig", CollectionClaims.FUNCTIONS_MESSAGE);
		assertClaimKillsItsMutant("a-20", "FunctionsUnguarded");
	}

	/** #220: a Map parameter of a settings step has no finite domain, and the command's output says so. */
	@Test
	void issue220_aMapParameterOfASettingsStepIsRefusedByNameAndNoFileIsWritten() throws IOException {
		Path model = ChoiceJudges.modelFile("models/mapparam.use");
		Path cwd = Env.tempDir("u12-220");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(List.of("Error: tla: MAP_PARAMETER C::put: settings step with Map parameter 'm' has no finite domain"), run.matching("Error:"), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u12-220q"), model, "tla out"), run.transcript());
		assertFalse(Files.exists(cwd.resolve("out")) && !specFiles(cwd.resolve("out")).isEmpty(), "no spec is written");
	}

	/** 2.21: USE's grammar has no Map comprehension, so its parser stops and the plugin is never reached. */
	@Test
	void item221_aMapComprehensionStopsAtUsesParserWithNoTlaLine() {
		Path model = ChoiceJudges.modelFile("models/mapcomp.use");
		var run = UseShell.run(Env.tempDir("u12-221"), Optional.of(model), false, "tla out");
		assertTrue(run.lines().stream().anyMatch(l -> l.endsWith("mapcomp.use:line 13:18 no viable alternative at input 'in'")), run.transcript());
		assertEquals(List.of(), run.matching("tla:"), run.transcript());
		assertEquals(1, UseShell.exitCode(Env.tempDir("u12-221q"), model, "tla out"), run.transcript());
	}

	/** Class 4.6: powerset and functions at the empty input, the limit and the limit plus one, with USE's value or USE's message. */
	@Test
	void theLimitsAtTheEmptyInputTheLimitAndTheLimitPlusOneAgreeWithUse() {
		Path limits = ChoiceJudges.modelFile("models/limits.use");
		var ok = UseShell.run(Env.tempDir("u12-lim"), Optional.of(limits), false, CHECK);
		assertEquals(List.of(), ok.matching("Error:"), ok.transcript());
		assertEquals(0, UseShell.exitCode(Env.tempDir("u12-limq"), limits, CHECK), ok.transcript());
		var use = UseShell.run(Env.tempDir("u12-lim-use"), Optional.of(limits), false, "!create c : C", "check");
		assertTrue(use.lines().stream().anyMatch(l -> l.startsWith("checked 6 invariants") && l.endsWith(", 0 failures.")), use.transcript());
		assertOver("models/limits-over.use", "powerset() of a set with 17 elements would have 2^17 elements; the limit is 16 elements.",
				"Set{1..17}->powerset()");
		assertOver("models/fn-over-domain.use", "functions() from a set with 17 elements to a set with 2 elements would have 2^17 elements; the limit is 65536 elements.",
				"Set{1..17}->functions(Set{1, 2})");
		assertOver("models/fn-over-range.use", "functions() from a set with 1 elements to a set with 65537 elements would have 65537^1 elements; the limit is 65536 elements.",
				"Set{1}->functions(Set{1..65537})");
	}

	private static void assertOver(String resource, String message, String expression) {
		Path model = ChoiceJudges.modelFile(resource);
		var run = UseShell.run(Env.tempDir("u12-over"), Optional.of(model), false, CHECK);
		assertEquals(List.of("Error: tla: EVALUATION_ERROR " + message), run.matching("Error:"), run.transcript());
		assertEquals(14, UseShell.exitCode(Env.tempDir("u12-overq"), model, CHECK), run.transcript());
		var use = UseShell.run(Env.tempDir("u12-over-use"), Optional.of(model), false, "? " + expression);
		assertTrue(use.lines().contains("-> Could not evaluate. " + message), use.transcript());
	}

	/** A settings step takes the domain of its parameter from param_x or from domain_T, and refuses a parameter with neither. */
	@Test
	void aSettingsStepParameterTakesItsDomainFromParamOrDomainAndIsRefusedWithNeither() throws IOException {
		for (String resource : List.of("models/step-param.use", "models/step-domain.use")) {
			Path model = ChoiceJudges.modelFile(resource);
			var run = UseShell.run(Env.tempDir("u12-step"), Optional.of(model), false, CHECK);
			assertEquals(List.of(), run.matching("Error:"), resource + "\n" + run.transcript());
			TlcVerdict verdict = StepRun.checked(ClaimModels.lowered(Env.resource(resource), new NoConstants()), Optional.empty());
			assertTrue(verdict instanceof NoError ok && ok.distinct() == 6, resource + ": " + verdict);
		}
		Path none = ChoiceJudges.modelFile("models/step-nodomain.use");
		Path cwd = Env.tempDir("u12-step-none");
		var run = UseShell.run(cwd, Optional.of(none), false, "tla out");
		List<String> errors = run.matching("Error: tla:");
		assertEquals(1, errors.size(), run.transcript());
		assertTrue(errors.get(0).startsWith("Error: tla: UNKNOWN_MODEL_ELEMENT C::add") && errors.get(0).contains("a parameter of a settings step with no domain"), errors.get(0));
		assertEquals(4, UseShell.exitCode(Env.tempDir("u12-step-noneq"), none, "tla out"), run.transcript());
		assertFalse(Files.exists(cwd.resolve("out")) && !specFiles(cwd.resolve("out")).isEmpty(), "no spec is written");
	}

	/** A model that calls none of the new operators keeps its spec text: each prelude operator is written only when the module calls it. */
	@Test
	void theSpecHoldsTheNewPreludeOperatorsOnlyWhenTheModuleCallsThem() throws IOException {
		for (String name : List.of("PowersetGuard", "FunctionsGuard", "FunsOver", "MapGet", "BagUnion", "UseSubSeq")) {
			assertPrelude(Env.model("b/probe-clock.use"), "ClockProbe", name, false);
		}
		assertPrelude(Env.model("a/powerset.use"), "U1", "PowersetGuard", true);
		assertPrelude(Env.model("a/powerset.use"), "U1", "FunctionsGuard", false);
		assertPrelude(Env.model("a/funset.use"), "FunSet", "FunctionsGuard", true);
		assertPrelude(Env.model("a/funset.use"), "FunSet", "FunsOver", true);
		assertPrelude(Env.model("a/funset.use"), "FunSet", "PowersetGuard", false);
		assertPrelude(Env.model("a/map.use"), "MapAttr", "MapGet", true);
		assertPrelude(Env.model("a/s1.use"), "S1", "UseSubSeq", true);
		assertPrelude(Env.model("a/s3.use"), "S3", "BagUnion", true);
	}

	private static void assertPrelude(Path file, String module, String operator, boolean present) throws IOException {
		Path cwd = Env.tempDir("u12-prelude");
		var run = UseShell.run(cwd, Optional.of(file), false, "tla out");
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		String tla = Files.readString(cwd.resolve("out/" + module + ".tla"));
		assertEquals(present, tla.contains(operator), module + (present ? " calls " : " does not call ") + operator);
	}
}
