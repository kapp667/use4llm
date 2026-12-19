package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Removals;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims a-21 to a-23 of the U11 spec: a Real attribute, a bare pow and a sortedBy with a String key are refused with a code and
 * a message that name them, no file is written, and the exit code under -q is 2. The claims a-1 to a-8, b-1, b-2 and n-1 are
 * ExprClaimsTest.
 */
class ExprRefusalsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	@Test
	void a21_aRealAttributeIsRemovedFromTheSliceByNameAndType() throws IOException {
		Removals.assertSliced(Env.model("a/real.use"), RefusalCode.REAL_TYPE, "C::r");
		assertClaimKillsItsMutant("a-21", "DisableRealType");
	}

	@Test
	void a22_aBarePowRemovesTheOperationThatHoldsIt() throws IOException {
		Removals.assertSliced(Env.model("a/barepow.use"), RefusalCode.BARE_POW, "C::barePow");
		assertClaimKillsItsMutant("a-22", "DisableBarePow");
	}

	@Test
	void a23_aSortedByWithAStringKeyRemovesTheOperationThatHoldsIt() throws IOException {
		Removals.assertSliced(Env.model("a/sortstring.use"), RefusalCode.SORT_STRING_KEY, "C::sortString");
		assertClaimKillsItsMutant("a-23", "DisableSortStringKey");
	}
}
