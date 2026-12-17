package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.support.Env;

/** The 12 live claims of U3 hold on the plugin, and each mutant of coverage.tsv makes its claim fail. Claims T5 and T6 run here too. */
class StepClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));

	static Stream<String> ids() {
		return Stream.of("b-3", "b-4", "b-5", "b-12", "b-13", "b-14", "b-15", "b-16", "b-29", "b-33", "b-34", "b-36");
	}

	private static CoverageRow row(String id) {
		return ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("ids")
	void theClaimHoldsOnThePluginAndItsMutantIsKilled(String id) {
		LiveClaim claim = new StepClaims().apply(row(id));
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		Mutation mutant = ClaimHarness.mutation(row(id).mutation().orElseThrow());
		assertFalse(claim.holds(Optional.of(mutant)), id + " fails on " + row(id).mutation().get());
	}

	// ---- decision D-8: a call that fails in USE has no successor in TLA+ ----

	private static final java.util.regex.Pattern CELL = java.util.regex.Pattern.compile("\\(\\w+_1 :> (.*)\\)");

	private static java.nio.file.Path resourceFile(String name) {
		try {
			java.nio.file.Path file = Env.tempDir("d8").resolve(name);
			java.nio.file.Files.writeString(file, Env.resource("models/" + name));
			return file;
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static List<String> useLines(String model, String... commands) {
		return org.tzi.use.tla.support.UseShell.run(Env.tempDir("d8-use"), Optional.of(resourceFile(model)), false, commands).lines();
	}

	/** The values of C_n over the states where the one object is alive, from TLC's state graph. The verdict must be NoError. */
	private static Set<String> reachableN(String model) {
		var verdict = StepRun.verdict(ClaimModels.lowered(Env.resource("models/" + model), new org.tzi.use.tla.read.NoConstants()), Optional.empty());
		assertTrue(verdict.isPresent(), "the plugin generates a spec for " + model + " that TLC runs with no warning (an EXCEPT on a missing field is a failed call, not a step)");
		assertTrue(verdict.get() instanceof NoError, "TLC reports no violation on " + model + ", got " + verdict.get());
		var graph = ((NoError) verdict.get()).graph().orElseThrow();
		Set<String> values = new java.util.TreeSet<>();
		graph.states().values().forEach(s -> {
			if (!s.values().get("C").equals("{}")) {
				var m = CELL.matcher(s.values().get("C_n").trim());
				assertTrue(m.matches(), s.values().get("C_n"));
				values.add(m.group(1));
			}
		});
		return values;
	}

	@Test
	void D8_aDuplicateInsertFailsTheCallInUseAndHasNoSuccessorInTla() {
		var use = useLines("step-fails-dup-link.use", "!create c : C", "!c.dup()", "?c.n", "!c.dup()", "?c.n");
		assertTrue(use.contains("Error: Link `R' between (c,c) already exist."), use.toString());
		assertTrue(use.stream().filter(l -> l.equals("-> 1 : Integer")).count() == 2, "n stays 1 after the failed call: " + use);
		assertTrue(reachableN("step-fails-dup-link.use").equals(Set.of("0", "1")), "TLA+ reaches the values of n that USE reaches");
	}

	@Test
	void D8_aDuplicateInsertAfterAnotherStatementUndoesThatStatementToo() {
		var use = useLines("step-fails-dup-link-late.use", "!create c : C", "!c.dup()", "?c.n", "!c.dup()", "?c.n");
		assertTrue(use.contains("Error: Link `R' between (c,c) already exist."), use.toString());
		assertTrue(use.stream().filter(l -> l.equals("-> 1 : Integer")).count() == 2, "n stays 1 after the failed call: " + use);
		assertTrue(reachableN("step-fails-dup-link-late.use").equals(Set.of("0", "1")), "TLA+ reaches the values of n that USE reaches");
	}

	@Test
	void D8_anAssignmentThroughAnUndefinedReceiverFailsTheCallAndHasNoSuccessor() {
		var use = useLines("step-fails-undef-receiver.use", "!create c : C", "!c.und()", "?c.n");
		assertTrue(use.stream().anyMatch(l -> l.startsWith("Error: ") && l.contains("undefined")), use.toString());
		assertTrue(use.contains("-> 0 : Integer"), "n stays 0: " + use);
		assertTrue(reachableN("step-fails-undef-receiver.use").equals(Set.of("0")), "TLA+ keeps n at 0, as USE does");
	}

	@Test
	void D8_anInsertWithAnUndefinedEndFailsTheCallAndHasNoSuccessor() {
		var use = useLines("step-fails-undef-end.use", "!create c : C", "!c.und()", "?c.n", "?c.a->size()");
		assertTrue(use.contains("Error: The value of rValue `d' is undefined."), use.toString());
		assertTrue(use.stream().filter(l -> l.equals("-> 0 : Integer")).count() == 2, "n and the link count stay 0: " + use);
		assertTrue(reachableN("step-fails-undef-end.use").equals(Set.of("0")), "TLA+ keeps n at 0, as USE does");
	}

	// ---- b-13: the else branch of op_if_else is reached ----

	@Test
	void B13_theElseBranchIsReachedFromAStateWhereBIsFalse() {
		var verdict = StepRun.verdict(ClaimModels.copy("base"), Optional.empty()).orElseThrow();
		var graph = ((NoError) verdict).graph().orElseThrow();
		assertTrue(graph.edges().stream().anyMatch(e -> {
			var from = graph.states().get(e.from()).values();
			var to = graph.states().get(e.to()).values();
			return from.get("C_b").contains("FALSE") && from.get("C_n").contains(":> 0") && to.get("C_n").contains(":> 2");
		}), "a call step takes the else branch: n goes from 0 to 2 with b false");
	}

	/** U14 S13 (#213 item 3): a mutant whose TLC run fails is an error of the claim, not a kill. */
	@Test
	void U14_S13_aMutantWhoseTlcRunFailsFailsTheClaimInsteadOfKillingTheMutant() {
		LiveClaim claim = new StepClaims().apply(row("b-34"));
		assertTrue(claim.holds(Optional.empty()), "b-34 holds on the plugin");
		assertThrows(AssertionError.class, () -> claim.holds(Optional.of(ExprChanges.stringForNumber())));
	}

	@Test
	void H13_everyMutationOfTheTwelveRowsIsATypedMutationClass() {
		ids().forEach(id -> assertTrue(ClaimHarness.mutation(row(id).mutation().orElseThrow()) != null, id));
	}

	@Test
	void T5_theSameModelGivesTheSameDistinctStateCountTwice() {
		var first = StepRun.verdict(ClaimModels.constProbe(3, 1, 2), Optional.empty()).orElseThrow();
		var second = StepRun.verdict(ClaimModels.constProbe(3, 1, 2), Optional.empty()).orElseThrow();
		assertTrue(first instanceof NoError a && second instanceof NoError b && a.distinct() == 5 && b.distinct() == 5, first + " " + second);
	}

	@Test
	void T6_theMainModuleOfEveryLiveClaimParsesInSanyWithNoWarning() {
		var specs = List.of(ClaimModels.spec(ClaimModels.constProbe(3, 1, 2)), ClaimModels.spec(ClaimModels.constProbe(0)),
				ClaimModels.spec(ClaimModels.copy("base")), ClaimModels.spec(ClaimModels.clock(3, true)), ClaimModels.spec(ClaimModels.init()),
				ClaimModels.spec(ClaimModels.assertHolds()), ClaimModels.spec(ClaimModels.undef()));
		for (var spec : specs) {
			var sany = org.tzi.use.tla.support.Gen.sany(spec);
			assertTrue(sany.exit() == 0 && !sany.output().toLowerCase(java.util.Locale.ROOT).contains("warning"), sany.output());
		}
	}
}
