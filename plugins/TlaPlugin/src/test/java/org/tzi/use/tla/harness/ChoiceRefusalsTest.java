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
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;
import org.tzi.use.tla.support.Removals;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims C3 to C9 of the U7 spec: each shape of choice that the plugin does not lower is refused with its message, the
 * run exits 4 with -q, and no spec is written (the verdict file is the only file left). The rule that refuses is the claim's mutant: with it disabled, the
 * refusal is gone.
 */
class ChoiceRefusalsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));

	/** The shell stops with the given line, exit code 4 with -q, and leaves only the verdict file in out/. */
	private static void assertShellRefuses(Path model, String line) throws IOException {
		Path cwd = Env.tempDir("u7-refuse");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertEquals(List.of(line), run.matching("Error: tla:"), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u7-refuse-q"), model, "tla out"));
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd), run.transcript());
	}

	/** Every refusal of the model text under the disabled rules: those of the read stage, or else those of the plan. */
	private static List<Refusal> refusals(String text, Set<RefusalCode> disabled) {
		Outcome<LoweredModel> read = Steps.read(Models.compile(text), new NoConstants(), disabled);
		if (read instanceof Refused<LoweredModel> refused) {
			return refused.refusals().toList();
		}
		Outcome<Program> planned = CoreTestPort.plan(((Ok<LoweredModel>) read).value(), disabled);
		return planned instanceof Refused<Program> refused ? refused.refusals().toList() : List.of();
	}

	private static boolean refuses(String text, Set<RefusalCode> disabled, RefusalCode code, String element) {
		return refusals(text, disabled).stream().anyMatch(r -> r.code() == code && r.site().element().equals(element));
	}

	/** The init operation is removed, so the slice cannot run: EMPTY_SLICE first, then the lowering refusal, exit 4 with -q, and no spec. */
	private static void assertShellEmptiesTheSlice(Path model, String loweringLine) throws IOException {
		Path cwd = Env.tempDir("u16-empty-init");
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		List<String> errors = run.matching("Error: tla:");
		assertEquals(2, errors.size(), run.transcript());
		assertTrue(errors.get(0).startsWith("Error: tla: EMPTY_SLICE World::setup: the slice cannot run: INIT_OPERATION_REMOVED"), run.transcript());
		assertEquals(loweringLine, errors.get(1), run.transcript());
		assertEquals(4, UseShell.exitCode(Env.tempDir("u16-empty-init-q"), model, "tla out"));
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd), run.transcript());
	}

	/** The construct removes the operation from the slice, and with the rule disabled the operation stays translated. */
	private static void assertRuleRemoves(Path model, String resource, String element) throws IOException {
		Removals.assertSliced(model, RefusalCode.CHOICE_OUTSIDE_PROCESS, element);
		String text = Env.resource(resource);
		assertTrue(Removal.removed(Steps.read(Models.compile(text), new NoConstants(), Set.of()), RefusalCode.CHOICE_OUTSIDE_PROCESS, element));
		assertFalse(Removal.removed(Steps.read(Models.compile(text), new NoConstants(), Set.of(RefusalCode.CHOICE_OUTSIDE_PROCESS)), RefusalCode.CHOICE_OUTSIDE_PROCESS, element));
	}

	/** The refusal is there on the plugin and gone when its rule is disabled: the claim cannot pass on another rule. */
	private static void assertRuleRefuses(String resource, String element) {
		String text = Env.resource(resource);
		assertTrue(refuses(text, Set.of(), RefusalCode.CHOICE_OUTSIDE_PROCESS, element), refusals(text, Set.of()).toString());
		assertFalse(refuses(text, Set.of(RefusalCode.CHOICE_OUTSIDE_PROCESS), RefusalCode.CHOICE_OUTSIDE_PROCESS, element));
	}

	@Test
	void C3_anEitherInTheInitOperationRemovesItAndEmptiesTheSlice() throws IOException {
		assertShellEmptiesTheSlice(Env.model("b/refuse-either-outside.use"), "Error: tla: CHOICE_OUTSIDE_PROCESS World::setup: an either outside a process step is not supported.");
		
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals("b-41")).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED));
		assertEquals("DisableChoiceOutsideProcess", row.mutation().orElseThrow());
		LiveClaim claim = new AllClaims().apply(row);
		assertTrue(claim.holds(Optional.empty()), "b-41 holds on the plugin");
		assertFalse(claim.holds(Optional.of(ClaimHarness.mutation("DisableChoiceOutsideProcess"))), "b-41 fails with its rule disabled");
	}

	@Test
	void C4_aWithInTheInitOperationRemovesItAndEmptiesTheSlice() throws IOException {
		assertShellEmptiesTheSlice(ChoiceJudges.modelFile("models/refuse-with-init.use"), "Error: tla: CHOICE_OUTSIDE_PROCESS World::setup: a with outside a process step is not supported.");
		assertRuleRefuses("models/refuse-with-init.use", "World::setup");
	}

	@Test
	void C5_anEitherInAStepOfCallRecordsRemovesItsOperationFromTheSlice() throws IOException {
		assertRuleRemoves(ChoiceJudges.modelFile("models/refuse-either-calls.use"), "models/refuse-either-calls.use", "Buf::bump");
	}

	@Test
	void C6_anEitherInAHelperOperationOfAProcessClassIsRemovedFromTheSliceNotPassedInSilence() throws IOException {
		assertRuleRemoves(ChoiceJudges.modelFile("models/refuse-either-helper.use"), "models/refuse-either-helper.use", "Worker::bump");
	}

	@Test
	void C7_aLabelInsideAnEitherBranchRemovesItsOperationFromTheSlice() throws IOException {
		Removals.assertSliced(ChoiceJudges.modelFile("models/refuse-label-in-either.use"), RefusalCode.UNKNOWN_STATEMENT, "Worker::run");
	}

	@Test
	void C8_aGotoInsideAWithBodyRemovesItsOperationFromTheSlice() throws IOException {
		Removals.assertSliced(ChoiceJudges.modelFile("models/refuse-goto-in-with.use"), RefusalCode.UNKNOWN_STATEMENT, "Worker::run");
	}

	/** USE's compiler refuses a with over a Sequence before the plugin runs, so no plugin row exists for it. */
	@Test
	void C9_aWithOverASequenceDoesNotLoadAndNoSpecIsWritten() throws IOException {
		Path cwd = Env.tempDir("u7-sequence");
		var run = UseShell.run(cwd, Optional.of(ChoiceJudges.modelFile("models/refuse-with-sequence.use")), false, "tla out");
		assertFalse(run.matching("The range of with must be a Set, found `Sequence(Integer)'.").isEmpty(), run.transcript());
		// USE may stop before the tla command runs, so the verdict file may be absent. Whatever is there is no spec.
		assertTrue(UseShell.outFiles(cwd).stream().allMatch(name -> name.equals("tla-verdict.json")), run.transcript());
	}
}
