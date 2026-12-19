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
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims a-1 to a-8, b-1, b-2 and n-1 of the U11 spec: the standard OCL operations of core.use and probe-query.use lower to TLA+,
 * query operations become RECURSIVE operators, and div and mod are USE's. Each claim runs the real shell, TLC and USE's own
 * evaluator, and its broken variant must fail it. The refusals a-21 to a-23 are ExprRefusalsTest.
 */
class ExprClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	/** USE's rows of probe-query.use in the five states that the four calls reach, as TLC prints them. */
	private static final Set<String> QUERY_ROWS = Set.of("<<0, 6, 4, 1>>", "<<1, 6, 4, 1>>", "<<2, 6, 4, 2>>", "<<4, 6, 4, 24>>", "<<6, 6, 4, 720>>");

	/** One run of the shell on core.use, USE's own check and TLC's verdict. Run once, read by the claims a-1 to a-8. */
	private static final class CoreShell {
		static final Path CWD = Env.tempDir("u11-core");
		static final UseShell.Run RUN = UseShell.run(CWD, Optional.of(Env.model("a/core.use")), false, CHECK, "exit");
		static final List<String> USE_CHECKS = ExprProbe.useCoreChecks(Env.model("a/core.use"));
		/** TLC's verdict, or the failure that stopped the run: a stage that refuses is a failed claim, and must not hide behind a failed class initializer. */
		static final Object VERDICT = verdict();

		private static Object verdict() {
			try {
				return StepRun.checked(ClaimModels.lowered(ExprChanges.coreText(), new NoConstants()), Optional.empty());
			} catch (RuntimeException | AssertionError e) {
				return e;
			}
		}
	}

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	/**
	 * The layers of a-1 to a-8. The shell writes the spec of core.use and TLC finds no violated invariant. TLC reaches the 4
	 * states of the model. USE's own check finds the 27 invariants true at n = 0, 1 and 2. A copy with the claim's first
	 * invariant negated gives InvariantViolated of that invariant.
	 */
	private static void assertCoreAgreesWithUse(String claimId) {
		assertEquals(List.of(), CoreShell.RUN.matching("Error:"), CoreShell.RUN.transcript());
		assertEquals(3, CoreShell.USE_CHECKS.size(), String.join("\n", CoreShell.USE_CHECKS));
		CoreShell.USE_CHECKS.forEach(l -> assertTrue(l.startsWith("checked 27 invariants") && l.endsWith(", 0 failures."), l));
		assertTrue(CoreShell.VERDICT instanceof NoError ok && ok.distinct() == 4, String.valueOf(CoreShell.VERDICT));
		String negated = ExprClaims.FIRST_INVARIANT.get(Integer.parseInt(claimId.substring(2)) - 1);
		TlcVerdict violated = StepRun.checked(ClaimModels.lowered(ExprChanges.negated(negated), new NoConstants()), Optional.empty());
		assertTrue(violated instanceof InvariantViolated v && v.name().equals(negated), negated + " negated: " + violated);
	}

	@Test
	void a1_theFirstArmWhoseGuardHoldsIsTakenInANestedIf() {
		assertCoreAgreesWithUse("a-1");
		assertClaimKillsItsMutant("a-1", "OverlapTakesLast");
	}

	@Test
	void a2_boundedQuantifiersAndSetOperationsAgreeWithUse() {
		assertCoreAgreesWithUse("a-2");
		assertClaimKillsItsMutant("a-2", "EmptyExistsTrue");
	}

	@Test
	void a3_collectThenAsSetIsASetMap() {
		assertCoreAgreesWithUse("a-3");
		assertClaimKillsItsMutant("a-3", "CollectDropsBody");
	}

	@Test
	void a4_arithmeticRangesAndUnaryMinusAgreeWithUse() {
		assertCoreAgreesWithUse("a-4");
		assertClaimKillsItsMutant("a-4", "RangeNeverEmpty");
	}

	@Test
	void a5_stringsConcatInTheOrderOfItsArguments() {
		assertCoreAgreesWithUse("a-5");
		assertClaimKillsItsMutant("a-5", "ConcatSwapped");
	}

	@Test
	void a6_anyOnASequencePicksTheFirstMatch() {
		assertCoreAgreesWithUse("a-6");
		assertClaimKillsItsMutant("a-6", "AnySeqLast");
	}

	@Test
	void a7_anUndefinedIntegerIsUndefined() {
		assertCoreAgreesWithUse("a-7");
		assertClaimKillsItsMutant("a-7", "UndefIsZero");
	}

	@Test
	void a8_aQueryIsARecursiveOperatorAndAnUpdateOfNKeepsS() throws IOException {
		assertCoreAgreesWithUse("a-8");
		String tla = Files.readString(CoreShell.CWD.resolve("out/Core.tla"));
		assertTrue(tla.contains("RECURSIVE C_fact(_, _)"), tla);
		assertTrue(tla.contains("C_fact(self, p__k) =="), tla);
		assertClaimKillsItsMutant("a-8", "UpdateResetsSeq");
	}

	@Test
	void b1_theQueryOperatorsParseAndFactOfThreeBreaksBoundedAfterTwoSteps() {
		Path model = Env.model("b/probe-query.use");
		var run = UseShell.run(Env.tempDir("u11-b1"), Optional.of(model), false, CHECK, "exit");
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED bounded after 2 steps"), run.matching("Error:"), run.transcript());
		assertEquals(12, UseShell.exitCode(Env.tempDir("u11-b1q"), model, CHECK, "exit"));
		var use = UseShell.run(Env.tempDir("u11-b1u"), Optional.of(model), false, "!create c : C", "!c.op_use_recursive()", "check");
		assertEquals(1, use.matching("`C::bounded': FAILED").size(), use.transcript());
		assertClaimKillsItsMutant("b-1", "InvariantDropped");
	}

	@Test
	void b2_theQueryOperatorsGiveTheRowsOfUSEInTheSixStatesOfTheModel() {
		GeneratedSpec spec = ClaimModels.spec(ClaimModels.lowered(ClaimModels.handoverText("b/probe-query.use"), new NoConstants()));
		assertTrue(spec.main().tla().contains("RECURSIVE C_fact(_, _)"), spec.main().tla());
		assertTrue(spec.main().tla().contains("RECURSIVE C_twice(_, _)"), spec.main().tla());
		ExprProbe.Printed tlc = ExprProbe.withRowInvariant(spec, ExprClaims.QUERY_ROW);
		assertTrue(tlc.noError());
		assertEquals(6, tlc.distinct());
		assertEquals(QUERY_ROWS, tlc.rows());
		assertEquals(QUERY_ROWS, ExprProbe.useQueryRows(Env.model("b/probe-query.use"), ExprClaims.QUERY_PATHS), "USE's evaluator in the same states");
		assertClaimKillsItsMutant("b-2", "FactBaseZero");
	}

	@Test
	void n1_divAndModGiveTheValuesOfUSEForEveryPairOfTheTableAndUndefinedForAZeroDivisor() {
		GeneratedSpec spec = ClaimModels.spec(ClaimModels.lowered(Env.resource("models/divmod.use"), new NoConstants()));
		ExprProbe.Printed tlc = ExprProbe.withAssume(spec, ExprClaims.DIV_MOD_ASSUME);
		assertTrue(tlc.noError());
		Set<String> generated = ExprProbe.divModRows(tlc.rows());
		Set<String> use = ExprProbe.useDivModRows(ChoiceJudges.modelFile("models/divmod.use"), -20, 20, -5, 5);
		assertEquals(451, use.size());
		assertEquals(use, generated);
		assertTrue(generated.containsAll(Set.of("-7 2 -3 -1", "7 -2 -3 1", "-7 -2 3 -1", "0 3 0 0")), "USE's rounding toward zero and the sign of mod");
		for (int a = -20; a <= 20; a++) {
			assertTrue(generated.contains(a + " 0 U U"), "a div 0 and a mod 0 are undefined for a = " + a);
		}
		assertClaimKillsItsMutant("n-1", "DivFloors");
	}

	/** The prelude holds the operators that a module calls and no more, so that a model without them keeps its spec text. */
	@Test
	void theSpecHoldsUXorUseDivAndUseModOnlyWhenTheModuleCallsThem() throws IOException {
		assertPrelude(Env.model("b/probe-clock.use"), "ClockProbe", List.of(), List.of("UXor", "UseDiv", "UseMod"));
		assertPrelude(ChoiceJudges.modelFile("models/divmod.use"), "DivMod", List.of("UseDiv", "UseMod"), List.of("UXor"));
		assertPrelude(Env.model("a/core.use"), "Core", List.of("UXor", "UseDiv", "UseMod"), List.of());
	}

	/** U14 S11 (#252): a quantifier over a collection that is undefined has no value in USE, and TLC must reach the same state. */
	@Test
	void U14_S11_aQuantifierOverAnUndefinedCollectionIsCheckedAndHoldsLikeInUse() throws IOException {
		Path cwd = Env.tempDir("u14-quant");
		Path model = Files.writeString(cwd.resolve("quant.use"), Env.resource("models/u14-quant.use"));
		var judge = UseShell.run(Env.tempDir("u14-quant-use"), Optional.of(model), false, "!create c : C", "check");
		assertEquals(1, judge.matching("checking invariant (1) `C::AllPos': OK.").size(), "USE accepts the state: " + judge.transcript());
		var run = UseShell.run(cwd, Optional.of(model), false, CHECK);
		assertEquals(List.of(), run.matching("TLC_OUTPUT_UNKNOWN"), run.transcript());
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		assertEquals(0, UseShell.exitCode(cwd, model, CHECK));
		assertEquals(List.of("QuantProbe.cfg", "QuantProbe.tla", "tla-verdict.json"), UseShell.outFiles(cwd));
		assertEquals(1, run.matching("tla: slice removed=none omitted=none").size(), run.transcript());
		assertEquals(1, run.matching("tla: scope actions=C_new invariants=AllPos properties=none never_enabled=none distinct_states=2 initial_states=1").size(), run.transcript());
	}

	private static void assertPrelude(Path file, String module, List<String> present, List<String> absent) throws IOException {
		Path cwd = Env.tempDir("u11-prelude");
		var run = UseShell.run(cwd, Optional.of(file), false, "tla out");
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		String tla = Files.readString(cwd.resolve("out/" + module + ".tla"));
		present.forEach(name -> assertTrue(tla.contains(name), module + " calls " + name));
		absent.forEach(name -> assertFalse(tla.contains(name), module + " does not call " + name));
	}
}
