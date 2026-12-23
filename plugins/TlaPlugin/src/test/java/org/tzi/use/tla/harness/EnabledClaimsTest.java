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
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C1 to C4 of the U10 spec: p.oclIsEnabled() in an invariant lowers to TLA+ ENABLED of the process action. The shell
 * writes the spec of the U7 lock, TLC prints one row per state with the enabled value of each worker, and the rows equal
 * those of a hand-written PlusCal judge (resources/judges/u10) and the rows that the spec lists. The refusals C5 to C7 and the
 * unchanged specs of C8 are EnabledRefusalsTest.
 */
class EnabledClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));
	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";

	/** pc of p1, pc of p2, n, free, enabled p1, enabled p2: the 9 states of the lock, as the judge prints them. */
	private static final List<String> LOCK_ROWS = List.of(
			"<<\"Acq\", \"Acq\", 0, TRUE, TRUE, TRUE>>",
			"<<\"Acq\", \"Crit\", 0, FALSE, FALSE, TRUE>>",
			"<<\"Acq\", \"Done\", 9, TRUE, TRUE, FALSE>>",
			"<<\"Acq\", \"Rel\", 9, FALSE, FALSE, TRUE>>",
			"<<\"Crit\", \"Acq\", 0, FALSE, TRUE, FALSE>>",
			"<<\"Crit\", \"Done\", 9, FALSE, FALSE, FALSE>>",
			"<<\"Done\", \"Acq\", 9, TRUE, FALSE, TRUE>>",
			"<<\"Done\", \"Crit\", 9, FALSE, FALSE, FALSE>>",
			"<<\"Rel\", \"Acq\", 9, FALSE, TRUE, FALSE>>");

	/** The 5 states of the lock whose step Rel assigns through an undefined link, so that USE fails and undoes the step. */
	private static final List<String> LOCK_FAIL_ROWS = List.of(
			"<<\"Acq\", \"Acq\", 0, TRUE, TRUE, TRUE>>",
			"<<\"Acq\", \"Crit\", 0, FALSE, FALSE, TRUE>>",
			"<<\"Acq\", \"Rel\", 9, FALSE, FALSE, FALSE>>",
			"<<\"Crit\", \"Acq\", 0, FALSE, TRUE, FALSE>>",
			"<<\"Rel\", \"Acq\", 9, FALSE, FALSE, FALSE>>");

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		assertEquals(mutation, row.mutation().orElseThrow(), id + " names its mutant");
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation(mutation))), id + " fails on " + mutation);
	}

	/** The shell writes the spec of the model with no error line and exit code 0 under -q. Returns the out folder. */
	private static Path assertShellWrites(Path model, String module, String cwdName) {
		Path cwd = Env.tempDir(cwdName);
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(List.of(), run.matching("Error: tla:"), run.transcript());
		assertEquals(0, UseShell.exitCode(Env.tempDir(cwdName + "-q"), model, "tla out"));
		Path out = cwd.resolve("out");
		assertTrue(Files.exists(out.resolve(module + ".tla")) && Files.exists(out.resolve(module + ".cfg")), run.transcript());
		return out;
	}

	private static EnabledProbe.Rows probed(Path out, String module) throws IOException {
		return EnabledProbe.probed(module, Files.readString(out.resolve(module + ".tla")), Files.readString(out.resolve(module + ".cfg")));
	}

	@Test
	void C1_theEnabledValuesOfTheLockEqualTheJudgeInEveryOneOfTheNineStates() throws IOException {
		Path out = assertShellWrites(Env.model("b/u7-lock.use"), "Lock", "u10-lock");
		EnabledProbe.Rows generated = probed(out, "Lock");
		EnabledProbe.Rows judge = EnabledProbe.judge("lock");
		assertEquals(9, judge.distinct());
		assertEquals(LOCK_ROWS, judge.rows(), "the judge prints the rows of the spec");
		assertEquals(9, generated.distinct());
		assertEquals(judge.rows(), generated.rows());
		assertClaimKillsItsMutant("b-60", "EnabledFirstStepOnly");
	}

	@Test
	void C2_theSpecOfTheLockHoldsENABLEDOfTheDisjunctionOfTheStepsInThreeInvariants() throws IOException {
		Path out = assertShellWrites(Env.model("b/u7-lock.use"), "Lock", "u10-spec");
		List<String> tla = Files.readAllLines(out.resolve("Lock.tla"));
		assertTrue(tla.contains("SomeoneCanMove == \\A self \\in Lock : (\\E it__w \\in W : (ENABLED W_run_can(it__w)))"), String.join("\n", tla));
		assertTrue(tla.contains("EnP1 == \\A self \\in Lock : (\\E it__w \\in W : ((((W_id[it__w] = \"p1\")) = TRUE) /\\ (ENABLED W_run_can(it__w))))"), String.join("\n", tla));
		assertTrue(tla.contains("EnP2 == \\A self \\in Lock : (\\E it__w \\in W : ((((W_id[it__w] = \"p2\")) = TRUE) /\\ (ENABLED W_run_can(it__w))))"), String.join("\n", tla));
		assertTrue(tla.contains("W_run(r) == W_run_Acq(r) \\/ W_run_Crit(r) \\/ W_run_Rel(r)"), String.join("\n", tla));
		assertTrue(tla.contains("W_run_can(r) == W_run_can_Acq(r) \\/ W_run_can_Crit(r) \\/ W_run_can_Rel(r)"), String.join("\n", tla));
		List<String> cfg = Files.readAllLines(out.resolve("Lock.cfg"));
		assertTrue(cfg.containsAll(List.of("INVARIANT SomeoneCanMove", "INVARIANT EnP1", "INVARIANT EnP2")), String.join("\n", cfg));
	}

	@Test
	void C3_theCheckStopsAtEnP2AfterOneStepWhereTheSecondWorkerIsBlocked() {
		Path model = Env.model("b/u7-lock.use");
		var run = UseShell.run(Env.tempDir("u10-check"), Optional.of(model), false, CHECK);
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED EnP2 after 1 steps"), run.matching("Error: tla:"), run.transcript());
		assertEquals(12, UseShell.exitCode(Env.tempDir("u10-check-q"), model, CHECK));
	}

	@Test
	void C4_aStepThatUSEFailsAndUndoesLeavesTheFiveStatesOfTheJudgeAndTheirEnabledValues() throws IOException {
		Path out = assertShellWrites(ChoiceJudges.modelFile("models/lock-fail.use"), "Lock", "u10-lock-fail");
		// A check stops at the refused step. The steps that ENABLED reads leave it out, so TLC reaches every state of the judge.
		String tla = Files.readString(out.resolve("Lock.tla")).replace("\n====", "\nCanSpec == Init /\\ [][\\E r \\in W : W_run_can(r)]_vars\n====");
		String cfg = Files.readString(out.resolve("Lock.cfg")).replace("SPECIFICATION Spec", "SPECIFICATION CanSpec");
		EnabledProbe.Rows generated = EnabledProbe.probed("Lock", tla, cfg);
		EnabledProbe.Rows judge = EnabledProbe.judge("lockfail");
		assertEquals(5, judge.distinct());
		assertEquals(LOCK_FAIL_ROWS, judge.rows());
		assertEquals(5, generated.distinct());
		assertEquals(judge.rows(), generated.rows());
	}
}
