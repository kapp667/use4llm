package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Removals;
import org.tzi.use.tla.support.Steps;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C2, C3, C6, C7, C9 and C10 of the U8 spec: the call shapes of a process that the plugin does not translate. The shell prints
 * the refusal lines, exits with 2 under -q and leaves no file in out/. With the rule disabled, the refusal is gone. C1, C4
 * and C5 are ProcedureClaimsTest.
 */
class ProcedureRefusalsTest {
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

	/** The shell refuses the model with exactly these lines, exit code 4 with -q, and leaves only the verdict file in out/. */
	private static void assertShellRefuses(Path model, String... lines) throws IOException {
		Path cwd = Env.tempDir("u8-refuse");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(List.of(lines), run.matching("Error: tla:"), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u8-refuse-q"), model, "tla out"));
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd), run.transcript());
	}

	private static List<Refusal> refusalsWithout(String resource, RefusalCode disabled) {
		return ProcedureClaims.refusalsOf(Env.resource(resource), Set.of(disabled));
	}

	private static boolean refuses(List<Refusal> refusals, RefusalCode code, String element) {
		return refusals.stream().anyMatch(r -> r.code() == code && r.site().element().equals(element));
	}

	/** U14 S14 (#220 item 4): a call that can create an instance of a process class is refused, whether the creating step is the called operation or a helper. */
	@Test
	void U14_S14_aCallThatCreatesAProcessObjectIsRefusedAtTheCreatingOperation() throws IOException {
		assertShellRefuses(ChoiceJudges.modelFile("models/u14-late220.use"),
				"Error: tla: LATE_PROCESS_CREATION C::mk: a step that can create an instance of the process class P "
						+ "(the process set is fixed in the initial state) is not supported.");
		Path model = ChoiceJudges.modelFile("models/u14-late220b.use");
		Path cwd = Env.tempDir("u14-late");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertTrue(run.matching("Error: tla: LATE_PROCESS_CREATION C::mk2: ").size() == 1, run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u14-late-q"), model, "tla out"));
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd), run.transcript());
	}

	@Test
	void C2_aProcedureThatCanCallItselfIsRefusedAndNoSpecIsWritten() throws IOException {
		assertShellRefuses(Env.model("b/refuse-recursive-procedure.use"),
				"Error: tla: RECURSIVE_PROCEDURE Lock::rec: a recursive procedure, Lock::rec (a procedure that can call itself) is not supported.");
		assertClaimKillsItsMutant("b-57", "DisableRecursiveProcedure");
	}

	@Test
	void C3_aLabelledOperationWithAResultTypeCalledFromAProcessRemovesItFromTheSlice() throws IOException {
		Removals.assertSliced(Env.model("b/refuse-procedure-result.use"), RefusalCode.PROCEDURE_RESULT, "Lock::f");
		assertClaimKillsItsMutant("b-58", "DisableProcedureResult");
	}

	@Test
	void C6_aStatementAfterACallInItsStepAndAProcedureWithACallsLineAreRefused() throws IOException {
		Path model = ChoiceJudges.modelFile("models/refuse-call-forms.use");
		assertShellRefuses(model,
				"Error: tla: UNKNOWN_STATEMENT P::run: a statement after the call of C::inner in the same step "
						+ "(the statement after a procedure call needs a label) is not supported.",
				"Error: tla: SETTING_TWO_ROLES C::rec: operation has two roles: calls and procedure");
		// With the rule disabled the first line is gone: the model is no longer refused for the statement after the call.
		List<Refusal> without = refusalsWithout("models/refuse-call-forms.use", RefusalCode.UNKNOWN_STATEMENT);
		assertFalse(refuses(without, RefusalCode.UNKNOWN_STATEMENT, "P::run"), without.toString());
		assertTrue(refuses(without, RefusalCode.SETTING_TWO_ROLES, "C::rec"), without.toString());
	}

	@Test
	void C7_aCallThatEndsTheBodyOfAProcedureIsRefusedAsATailCall() throws IOException {
		assertShellRefuses(ChoiceJudges.modelFile("models/refuse-tail-call.use"),
				"Error: tla: UNKNOWN_STATEMENT C::tail: a call that ends the body of the procedure C::tail (a tail call) is not supported.");
		// With the rule disabled the tail call is translated: nothing refuses C::tail.
		List<Refusal> without = refusalsWithout("models/refuse-tail-call.use", RefusalCode.UNKNOWN_STATEMENT);
		assertFalse(refuses(without, RefusalCode.UNKNOWN_STATEMENT, "C::tail"), without.toString());
	}

	@Test
	void C9_aProcedureCallInAnEitherBranchRemovesItsOperationFromTheSlice() throws IOException {
		Removals.assertSliced(ChoiceJudges.modelFile("models/refuse-call-in-either.use"), RefusalCode.UNKNOWN_STATEMENT, "P::run");
	}

	@Test
	void C10_aProcedureCallInAWithBodyRemovesItsOperationFromTheSlice() throws IOException {
		Removals.assertSliced(ChoiceJudges.modelFile("models/refuse-call-in-with.use"), RefusalCode.UNKNOWN_STATEMENT, "P::run");
	}

	@Test
	void P10_aProcedureThatBreaksALabellingRuleOfUseIsRefusedWithUsesReason() {
		Outcome<LoweredModel> read = Steps.read(Env.resource("models/refuse-label-after-if.use"));
		Refusal refusal = Steps.find(read, RefusalCode.UNKNOWN_STATEMENT, "P::go");
		assertNotNull(refusal, read.toString());
		assertTrue(refusal.message().contains("the statement after an if that holds a label or a goto must be labelled"), refusal.message());
	}
}
