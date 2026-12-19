package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;

/** Claims H8 to H10, H12 and H13. H8, H9 and H13 run the real USE shell with the plugin jar. */
class ClaimHarnessTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));

	private static CoverageRow row(String id) {
		return ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
	}

	@Test
	void H8_a17HoldsOnThePluginAndItsMutantIsKilled() {
		LiveClaim claim = new RefusalClaims().apply(row("a-17"));
		assertTrue(claim.holds(Optional.empty()));
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation("DisableNoModel"))));
	}

	@Test
	void H9_b7HoldsOnThePluginAndTheGuessedValuesMutantIsKilled() {
		LiveClaim claim = new RefusalClaims().apply(row("b-7"));
		assertTrue(claim.holds(Optional.empty()));
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation("DisableConstantsUnset"))));
	}

	@Test
	void H10_aMutationThatLeavesThePredicateTrueIsCountedAndFailsTheRun() {
		Summary summary = ClaimHarness.run(List.of(row("a-17")), CLOSED, r -> mutant -> true);
		assertEquals(1, summary.survivingMutants());
		assertFalse(summary.ok());
		assertEquals("claims live=1 pending=0 failed=0 surviving-mutants=1", summary.line());
	}

	@Test
	void H10_aClaimThatFailsOnThePluginIsCountedAsFailed() {
		Summary summary = ClaimHarness.run(List.of(row("a-17")), CLOSED, r -> mutant -> false);
		assertEquals(1, summary.failed());
		assertFalse(summary.ok());
	}

	/** A mutant whose spec TLC cannot run is no kill: the claim run fails instead of returning false. */
	@Test
	void H13_aMutantWhoseTlcRunFailsFailsTheClaimRunInsteadOfKillingTheMutant() {
		LiveClaim claim = new AllClaims().apply(row("b-44"));
		assertTrue(claim.holds(Optional.empty()));
		assertThrows(AssertionError.class, () -> claim.holds(Optional.of(ExprChanges.stringForNumber())));
	}

	/** U14 S12 (#213 item 3): a mutant run that throws is an error of the run, and counts as failed. It is no kill and no survivor. */
	@Test
	void U14_S12_aMutantRunThatThrowsCountsAsAFailedClaim() {
		Summary byAssertion = ClaimHarness.run(List.of(row("a-17")), CLOSED, r -> mutant -> {
			if (mutant.isPresent()) {
				throw new AssertionError("TLC stopped on the mutant");
			}
			return true;
		});
		assertEquals("claims live=1 pending=0 failed=1 surviving-mutants=0", byAssertion.line());
		assertFalse(byAssertion.ok());
		Summary byException = ClaimHarness.run(List.of(row("a-17")), CLOSED, r -> mutant -> {
			if (mutant.isPresent()) {
				throw new IllegalStateException("the mutant has no model");
			}
			return true;
		});
		assertEquals("claims live=1 pending=0 failed=1 surviving-mutants=0", byException.line());
	}

	/**
	 * The run counts every row and writes the gate line. Each claim holds and each mutant dies here, so the line is the
	 * one the real run gives. ClaimRunPart0Test to ClaimRunPart2Test run the real claims and their mutants.
	 */
	@Test
	void H12_theRunWritesTheGateLineToTheWorkFolder() throws IOException {
		Summary summary = ClaimHarness.run(ROWS, CLOSED, r -> mutant -> mutant.isEmpty());
		ClaimHarness.write(summary, Env.work());
		assertEquals("claims live=72 pending=4 failed=0 surviving-mutants=0\n", Files.readString(Env.work().resolve("claims.txt")));
		assertTrue(summary.ok());
	}
}
