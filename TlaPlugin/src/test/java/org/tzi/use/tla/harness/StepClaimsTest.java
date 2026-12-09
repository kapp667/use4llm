package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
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
