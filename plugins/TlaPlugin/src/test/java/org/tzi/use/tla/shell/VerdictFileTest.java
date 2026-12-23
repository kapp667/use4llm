package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.RunVerdict;
import org.tzi.use.tla.api.VerdictOutcome;
import org.tzi.use.tla.store.SpecWriter;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Folder;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * Claims P1 to P12 of spec 15: each outcome of {@code tla} is readable from the exit status of {@code use -q} and from
 * {@code out/tla-verdict.json}. The judge of a verdict is the console line of the same run without {@code -q}, and the
 * outcome table of the spec.
 */
class VerdictFileTest extends VerdictClaims {
	@Test
	void P1_aPassingCheckExitsZeroAndWritesAPassVerdictWithTheCountsAndTheActions() throws IOException {
		Path model = stage("fire");
		Path cwd = model.getParent();
		assertEquals(0, quiet(model, check()));
		assertEquals(List.of("Fire.cfg", "Fire.tla", VERDICT), files(cwd, "out"));
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "distinct_states", "initial_states", "actions"), topKeys(verdict));
		assertEquals(1L, verdict.get("schema"));
		assertEquals("Fire", verdict.get("model"));
		assertEquals("pass", verdict.get("outcome"));
		assertEquals(0L, verdict.get("exit_status"));
		assertEquals(5L, verdict.get("distinct_states"));
		assertEquals(1L, verdict.get("initial_states"));
		assertEquals(List.of("Counter_new", "Counter_tick"), verdict.get("actions"));
	}

	@Test
	void P2_aViolatedInvariantExitsTwelveAndNamesTheInvariantAndTheSteps() throws IOException {
		Path model = stage("inv");
		Path cwd = model.getParent();
		Run loud = UseShell.run(cwd, Optional.of(model), false, check());
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED Small after 3 steps"), consoleErrors(loud), loud.transcript());
		Path quietCwd = stage("inv").getParent();
		assertEquals(12, quiet(quietCwd.resolve("inv.use"), check()));
		assertEquals(List.of("Inv.cfg", "Inv.tla", VERDICT), files(quietCwd, "out"));
		Map<String, Object> verdict = verdict(quietCwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "violated", "steps"), topKeys(verdict));
		assertEquals("invariant_violated", verdict.get("outcome"));
		assertEquals(12L, verdict.get("exit_status"));
		assertEquals(List.of("Small"), verdict.get("violated"));
		assertEquals(3L, verdict.get("steps"));
	}

	@Test
	void P3_aCheckOfASliceWithNoStepIsRefusedWritesOnlyTheVerdictFileAndNamesTheRemovedElements() throws IOException {
		Path model = stage("refused");
		Path quietCwd = model.getParent();
		assertEquals(4, quiet(model, check()));
		assertEquals(List.of(VERDICT), files(quietCwd, "out"));
		Map<String, Object> verdict = verdict(quietCwd, "out");
		assertEquals("refused", verdict.get("outcome"));
		assertEquals(4L, verdict.get("exit_status"));
		assertEquals(List.of("A::r:REAL_TYPE", "A::bump:UNKNOWN_OPERATION"), removedWithCode(verdict));
		List<Map<String, Object>> refusals = refusals(verdict);
		assertFalse(refusals.isEmpty());
		for (Map<String, Object> refusal : refusals) {
			assertEquals(List.of("code", "site", "message"), keys(refusal));
		}
		assertTrue(refusals.stream().noneMatch(r -> r.get("code").equals("REAL_TYPE") || r.get("code").equals("UNKNOWN_OPERATION")), "the removals are no refusals: " + refusals);
	}

	@Test
	void P4_threeViolatedPropertiesExitThirteenAndTheConsoleJoinsTheNamesWithOneCommaEach() throws IOException {
		Path model = stage("prop3");
		Run loud = UseShell.run(model.getParent(), Optional.of(model), false, check());
		List<String> lines = consoleErrors(loud);
		assertEquals(1, lines.size(), loud.transcript());
		assertTrue(lines.get(0).startsWith("Error: tla: PROPERTY_VIOLATED Eventually_C_isOne, Eventually_C_isThree, Eventually_C_isTwo after "), lines.get(0));
		assertFalse(lines.get(0).contains(",,"), lines.get(0));
		Path quietCwd = stage("prop3").getParent();
		assertEquals(13, quiet(quietCwd.resolve("prop3.use"), check()));
		Map<String, Object> verdict = verdict(quietCwd, "out");
		assertEquals("property_violated", verdict.get("outcome"));
		assertEquals(13L, verdict.get("exit_status"));
		assertEquals(List.of("Eventually_C_isOne", "Eventually_C_isThree", "Eventually_C_isTwo"), verdict.get("violated"));
	}

	@Test
	void P5_aDeadlockExitsElevenAfterFourSteps() throws IOException {
		Path model = stage("deadlock");
		Run loud = UseShell.run(model.getParent(), Optional.of(model), false, check());
		assertEquals(List.of("Error: tla: DEADLOCK after 4 steps"), consoleErrors(loud), loud.transcript());
		Path quietCwd = stage("deadlock").getParent();
		assertEquals(11, quiet(quietCwd.resolve("deadlock.use"), check()));
		Map<String, Object> verdict = verdict(quietCwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "steps"), topKeys(verdict));
		assertEquals("deadlock", verdict.get("outcome"));
		assertEquals(11L, verdict.get("exit_status"));
		assertEquals(4L, verdict.get("steps"));
	}

	@Test
	void P6_aFailedAssertExitsFourteenWithTheAssertMessage() throws IOException {
		Path model = stage("evalerr");
		Run loud = UseShell.run(model.getParent(), Optional.of(model), false, check());
		assertEquals(1, loud.matching("Counter::tick: assertion 'too big' failed").size(), loud.transcript());
		Path quietCwd = stage("evalerr").getParent();
		assertEquals(14, quiet(quietCwd.resolve("evalerr.use"), check()));
		Map<String, Object> verdict = verdict(quietCwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "message"), topKeys(verdict));
		assertEquals("evaluation_error", verdict.get("outcome"));
		assertEquals(14L, verdict.get("exit_status"));
		assertEquals("Counter::tick: assertion 'too big' failed", verdict.get("message"));
	}

	@Test
	void P7_aRunThatNeverLeavesTheInitialStateExitsFourWithTheCountsAndTheRefusal() throws IOException {
		Path model = stage("onlyinit");
		Path cwd = model.getParent();
		assertEquals(4, quiet(model, check()));
		assertEquals(List.of(VERDICT), files(cwd, "out"));
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "distinct_states", "initial_states", "actions", "refusals"), topKeys(verdict));
		assertEquals("refused", verdict.get("outcome"));
		assertEquals(4L, verdict.get("exit_status"));
		assertEquals(1L, verdict.get("distinct_states"));
		assertEquals(1L, verdict.get("initial_states"));
		assertEquals(List.of(), verdict.get("actions"));
		assertEquals(List.of("ONLY_INITIAL_STATES"), refusals(verdict).stream().map(r -> r.get("code")).toList());
	}

	@Test
	void P8_aStaleVerdictFileIsReplacedByTheRunsOwn() throws IOException {
		Path model = stage("inv");
		Path cwd = model.getParent();
		Files.createDirectories(cwd.resolve("out"));
		Files.writeString(cwd.resolve("out").resolve(VERDICT), "{\"schema\":1,\"model\":\"Old\",\"outcome\":\"pass\",\"exit_status\":0}\n");
		assertEquals(12, quiet(model, check()));
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals("Inv", verdict.get("model"));
		assertEquals("invariant_violated", verdict.get("outcome"));
	}

	@Test
	void P8_anInternalErrorLeavesAnInternalErrorVerdictAndNeverTheStaleFile() throws IOException {
		Path cwd = Env.tempDir("verdict-internal");
		Path out = Files.createDirectories(cwd.resolve("out"));
		Files.writeString(out.resolve(VERDICT), "{\"schema\":1,\"model\":\"Old\",\"outcome\":\"pass\",\"exit_status\":0}\n");
		RunVerdict internal = new RunVerdict(Optional.of("Fresh"), VerdictOutcome.INTERNAL_ERROR, Optional.empty(), List.of(), List.of(), Optional.empty(),
				Optional.of("the plugin broke its own contract"), List.of(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());
		assertTrue(SpecWriter.writeVerdict(internal, out) instanceof Ok<Path>);
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals("internal_error", verdict.get("outcome"));
		assertEquals(2L, verdict.get("exit_status"));
		assertEquals("Fresh", verdict.get("model"));
	}

	@Test
	void P9_anOutputFolderThatCannotBeWrittenExitsFourAndWritesNoVerdictFile() throws IOException {
		Path model = stage("fire");
		Path cwd = model.getParent();
		Path out = Files.createDirectories(cwd.resolve("out"));
		Files.writeString(out.resolve("Fire.cfg"), "\\* Generated by the USE TLA+ plugin from Fire, digest "
				+ "0000000000000000000000000000000000000000000000000000000000000000\nINIT Init\n");
		Folder.plantUnreadableFile(out, "Fire.tla");
		Run loud = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertFalse(loud.matching("tla: OUTPUT_UNWRITABLE out: output directory cannot be written").isEmpty(), loud.transcript());
		assertEquals(4, quiet(model, "tla out"));
		assertFalse(files(cwd, "out").contains(VERDICT), "no verdict file when the folder cannot be written: " + files(cwd, "out"));
	}

	@Test
	void P9_aUsageErrorExitsFourAndWritesNoFile() {
		Path model = stage("fire");
		Path cwd = model.getParent();
		assertEquals(4, quiet(model, "tla"));
		assertEquals(List.of(), files(cwd, "out"));
		assertTrue(Stream.of(cwd.toFile().list()).noneMatch(n -> n.equals(VERDICT)), "no verdict file in the working folder");
	}

	@Test
	void P10_withoutQuietTheExitStatusStaysZeroWhateverTheOutcome() throws IOException {
		Path model = stage("inv");
		Run run = UseShell.run(model.getParent(), Optional.of(model), false, check());
		assertEquals(0, run.exit(), run.transcript());
		assertEquals("invariant_violated", verdict(model.getParent(), "out").get("outcome"));
	}

	@Test
	void P11_twoOutcomesInOneScriptGiveTheLargestStatus() throws IOException {
		Path model = stage("inv");
		Path cwd = model.getParent();
		Files.writeString(cwd.resolve("refused.use"), Env.resource("verdict/refused.use"));
		// An invariant run (12), then a refused model (4) into another folder.
		assertEquals(12, quiet(model, check(), "open " + cwd.resolve("refused.use"), check().replace(" out", " out2")));
		assertEquals("invariant_violated", verdict(cwd, "out").get("outcome"));
		assertEquals("refused", verdict(cwd, "out2").get("outcome"));
	}

	@Test
	void P11_anInvariantRunFollowedByAFailedFinalCheckExitsTwelve() {
		Path model = stage("inv");
		assertEquals(12, quiet(model, check(), "!create c : Counter", "!c.n := 5"));
	}

	@Test
	void P11_aUsageRefusalFollowedByAFailedFinalCheckExitsFour() {
		Path model = stage("inv");
		assertEquals(4, quiet(model, "tla", "!create c : Counter", "!c.n := 5"));
	}

	@Test
	void P11_aUseErrorBeforeAnInvariantRunExitsTwo() {
		Path model = stage("inv");
		assertEquals(2, quiet(model, "!create x : NoSuchClass", check()));
	}

	@Test
	void P12_aPassingCheckFollowedByAUseErrorStillExitsTwo() {
		Path model = stage("fire");
		assertEquals(2, quiet(model, check(), "!create x : NoSuchClass"));
	}
}
