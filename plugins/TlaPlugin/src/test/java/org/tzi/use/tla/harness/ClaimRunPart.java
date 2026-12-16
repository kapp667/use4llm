package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;
import org.tzi.use.tla.support.Env;

/**
 * Claim H12 on the plugin: every live claim holds and its mutant dies. The rows of coverage.tsv split in PARTS by
 * index, and ClaimRunPart0Test to ClaimRunPart2Test each run one part, so each runs well inside the 300 s timeout of a
 * medium test. The whole run took 252 s on a Full run and more than 300 s on a pull-request run.
 */
final class ClaimRunPart {
	static final int PARTS = 3;

	private ClaimRunPart() {
	}

	static void check(int part) {
		List<CoverageRow> rows = ClaimParser.parse(Env.resource("coverage.tsv"));
		List<CoverageRow> mine = IntStream.range(0, rows.size()).filter(i -> i % PARTS == part).mapToObj(rows::get).toList();
		Summary summary = ClaimHarness.run(mine, ClaimParser.closedUnits(Env.resource("closed-units.txt")), new AllClaims());
		assertTrue(summary.live() > 0, summary.line());
		assertEquals(0, summary.failed(), summary.line());
		assertEquals(0, summary.survivingMutants(), summary.line());
	}
}
