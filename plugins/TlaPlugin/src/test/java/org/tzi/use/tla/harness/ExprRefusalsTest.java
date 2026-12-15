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
import org.tzi.use.tla.support.Env;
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

	/** The Error lines of the shell, with no file in out/ and exit code 2 under -q. */
	private static List<String> shellRefuses(String model) throws IOException {
		Path cwd = Env.tempDir("u11-refuse");
		var run = UseShell.run(cwd, Optional.of(Env.model(model)), false, "tla out");
		assertEquals(2, UseShell.exitCode(Env.tempDir("u11-refuse-q"), Env.model(model), "tla out"), run.transcript());
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			assertEquals(0, files.count(), run.transcript());
		}
		return run.matching("Error: tla:");
	}

	@Test
	void a21_aRealAttributeIsRefusedByNameAndTypeAndNoFileIsWritten() throws IOException {
		List<String> lines = shellRefuses("a/real.use");
		assertEquals("Error: tla: REAL_TYPE C::r: type Real of C::r is not supported.", lines.get(0), String.join("\n", lines));
		assertClaimKillsItsMutant("a-21", "DisableRealType");
	}

	@Test
	void a22_aBarePowIsRefusedWithAMessageThatNamesPowAndReal() throws IOException {
		assertEquals(List.of("Error: tla: BARE_POW C::barePow: operation pow(Integer, Integer), whose result is a Real, is not supported."),
				shellRefuses("a/barepow.use"));
		assertClaimKillsItsMutant("a-22", "DisableBarePow");
	}

	@Test
	void a23_aSortedByWithAStringKeyIsRefusedWithAMessageThatNamesTheKey() throws IOException {
		assertEquals(List.of("Error: tla: SORT_STRING_KEY C::sortString: sortedBy over Sequence(String) with a String key is not supported."),
				shellRefuses("a/sortstring.use"));
		assertClaimKillsItsMutant("a-23", "DisableSortStringKey");
	}
}
