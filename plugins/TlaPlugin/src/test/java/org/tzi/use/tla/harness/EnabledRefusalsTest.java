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
 * Claims C5 to C8 of the U10 spec: oclIsEnabled() is accepted in an invariant only, under and, or, not, implies, and exists
 * or forAll over allInstances(). Anywhere else the shell prints the refusal ENABLED_OUTSIDE_INVARIANT, writes no file and
 * exits with 2 under -q. An invariant that reads the enabled value of a refused process is refused with
 * ENABLED_OF_REFUSED_STEP. A receiver that is not a variable is refused. An invariant with no oclIsEnabled() keeps its spec.
 * C1 to C4 are EnabledClaimsTest.
 */
class EnabledRefusalsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String ONLY = "oclIsEnabled() is accepted in an invariant only, under and, or, not, implies, and exists or forAll over allInstances()";

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	/** The shell refuses the model with exactly these lines, exit code 2 with -q, and leaves no file in out/. */
	private static void assertShellRefuses(Path model, String... lines) throws IOException {
		Path cwd = Env.tempDir("u10-refuse");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(List.of(lines), run.matching("Error: tla:"), run.transcript());
		assertEquals(2, UseShell.exitCode(Env.tempDir("u10-refuse-q"), model, "tla out"));
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			assertEquals(0, files.count(), run.transcript());
		}
	}

	@Test
	void C5_oclIsEnabledInAStepIsRefusedAndTheInvariantsThatReadItsProcessAreRefusedWithIt() throws IOException {
		String refusedStep = "the invariant reads oclIsEnabled() of W::run, whose process is refused";
		assertShellRefuses(Env.model("b/refuse-enabled-body.use"),
				"Error: tla: ENABLED_OUTSIDE_INVARIANT W::run: " + ONLY,
				"Error: tla: ENABLED_OF_REFUSED_STEP Lock::SomeoneCanMove: " + refusedStep,
				"Error: tla: ENABLED_OF_REFUSED_STEP Lock::EnP1: " + refusedStep,
				"Error: tla: ENABLED_OF_REFUSED_STEP Lock::EnP2: " + refusedStep);
		assertClaimKillsItsMutant("b-62", "DisableEnabledOutsideInvariant");
	}

	@Test
	void C6_oclIsEnabledUnderAnEqualityInAnInvariantIsRefused() throws IOException {
		assertShellRefuses(ChoiceJudges.modelFile("models/enabled-under-eq.use"), "Error: tla: ENABLED_OUTSIDE_INVARIANT Lock::EqTrue: " + ONLY);
	}

	@Test
	void C7_oclIsEnabledOnAReceiverThatIsNotAVariableIsRefused() throws IOException {
		assertShellRefuses(ChoiceJudges.modelFile("models/enabled-not-variable.use"),
				"Error: tla: UNKNOWN_EXPRESSION W::PeerEnabled: expression oclIsEnabled() on a receiver that is not a variable is not supported.");
	}

	/** The invariant definitions of u10-keep.use as the plugin writes them before U10 (measured on the base): and, or, not and implies of parts with no oclIsEnabled() lower to one Holds each. */
	private static final List<String> KEPT = List.of(
			"deadline == \\A self \\in Clock : (((IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] <= 3))) = TRUE)",
			"both == \\A self \\in Clock : ((UAnd((IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] >= 0)), (IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] <= 3)))) = TRUE)",
			"either == \\A self \\in Clock : ((UOr((Clock_now[self] = 0), (IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] > 0)))) = TRUE)",
			"implied == \\A self \\in Clock : ((UOr(UNot((IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] > 2))), (IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] <= 3)))) = TRUE)",
			"negated == \\A self \\in Clock : ((UNot((IF ((Clock_now[self]) = Undef) THEN Undef ELSE (Clock_now[self] > 3)))) = TRUE)");

	@Test
	void C8_anInvariantWithoutOclIsEnabledKeepsItsSpecWhateverItsConnectives() throws IOException {
		Path cwd = Env.tempDir("u10-keep");
		var run = UseShell.run(cwd, Optional.of(ChoiceJudges.modelFile("models/u10-keep.use")), false, "tla out");
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		List<String> tla = Files.readAllLines(cwd.resolve("out/ClockProbe.tla"));
		String text = String.join("\n", tla);
		KEPT.forEach(line -> assertTrue(tla.contains(line), line + " in\n" + text));
		assertFalse(text.contains("ENABLED"), text);
		assertEquals(List.of("INVARIANT deadline", "INVARIANT both", "INVARIANT either", "INVARIANT implied", "INVARIANT negated"),
				Files.readAllLines(cwd.resolve("out/ClockProbe.cfg")).stream().filter(l -> l.startsWith("INVARIANT")).toList());
	}
}
