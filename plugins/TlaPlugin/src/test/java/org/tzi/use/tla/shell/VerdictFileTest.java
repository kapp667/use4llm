package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * Claims P1 to P12 of spec 15: each outcome of {@code tla} is readable from the exit status of {@code use -q} and from
 * {@code out/tla-verdict.json}. The judge of a verdict is the console line of the same run without {@code -q}, and the
 * outcome table of the spec.
 */
class VerdictFileTest {
	private static final String VERDICT = "tla-verdict.json";

	private static String check() {
		return "tla -check -tlc " + Env.tlcJar() + " out";
	}

	/** A fresh working folder that holds the model of test resource verdict/NAME.use. Returns the model file. */
	private static Path stage(String name) {
		try {
			Path cwd = Env.tempDir("verdict-" + name);
			return Files.writeString(cwd.resolve(name + ".use"), Env.resource("verdict/" + name + ".use"));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static int quiet(Path model, String... commands) {
		return UseShell.exitCode(model.getParent(), model, commands);
	}

	private static List<String> files(Path cwd, String folder) {
		Path out = cwd.resolve(folder);
		if (!Files.isDirectory(out)) {
			return List.of();
		}
		try (Stream<Path> list = Files.list(out)) {
			return list.map(p -> p.getFileName().toString()).sorted().toList();
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** The verdict file of the folder: one JSON object on one line with a trailing newline. */
	private static Map<String, Object> verdict(Path cwd, String folder) throws IOException {
		String text = Files.readString(cwd.resolve(folder).resolve(VERDICT));
		assertTrue(text.endsWith("\n") && text.indexOf('\n') == text.length() - 1, "one line with a trailing newline: " + text);
		return Json.object(text);
	}

	/** The keys of the verdict file without the two that U16 adds. Every run that read the model has {@code slice}. */
	private static List<String> topKeys(Map<String, Object> verdict) {
		assertTrue(verdict.containsKey("slice"), "a run that read the model writes its slice: " + verdict.keySet());
		return keys(verdict).stream().filter(k -> !k.equals("slice") && !k.equals("never_enabled")).toList();
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> slice(Map<String, Object> verdict) {
		return (List<Map<String, Object>>) verdict.get("slice");
	}

	private static List<String> removedWithCode(Map<String, Object> verdict) {
		return slice(verdict).stream().filter(e -> "removed".equals(e.get("status"))).map(e -> e.get("element") + ":" + e.get("code")).toList();
	}

	/** A run without -check on a whole model: the generated outcome, no counts, and every element translated. */
	private static void assertGenerated(Path cwd, String model) throws IOException {
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status"), topKeys(verdict));
		assertEquals(model, verdict.get("model"));
		assertEquals("generated", verdict.get("outcome"));
		assertEquals(0L, verdict.get("exit_status"));
		assertTrue(slice(verdict).stream().allMatch(e -> "translated".equals(e.get("status"))), verdict.toString());
	}

	private static List<String> keys(Map<String, Object> verdict) {
		return new ArrayList<>(verdict.keySet());
	}

	/** The {@code Error: tla:} lines of a run without -q: the console judge of a verdict. */
	private static List<String> consoleErrors(Run run) {
		return run.matching("Error: tla: ");
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> refusals(Map<String, Object> verdict) {
		return (List<Map<String, Object>>) verdict.get("refusals");
	}

	@Test
	void G1_aRunWithoutCheckExitsZeroAndWritesAGeneratedVerdictWithNoCountsAndNoRefusals() throws IOException {
		Path model = stage("fire");
		Path cwd = model.getParent();
		assertEquals(0, quiet(model, "tla out"));
		assertEquals(List.of("Fire.cfg", "Fire.tla", VERDICT), files(cwd, "out"));
		assertGenerated(cwd, "Fire");
	}

	@Test
	void G2_aRunWithoutCheckFollowedByExitWritesTheSameGeneratedVerdict() throws IOException {
		Path model = stage("fire");
		Path cwd = model.getParent();
		assertEquals(0, quiet(model, "tla out", "exit"));
		assertEquals(List.of("Fire.cfg", "Fire.tla", VERDICT), files(cwd, "out"));
		assertGenerated(cwd, "Fire");
	}

	@Test
	void G3_aRunWithoutCheckOnAModelWithAFailingInvariantIsGeneratedBecauseNoCheckRan() throws IOException {
		Path model = stage("inv");
		Path cwd = model.getParent();
		assertEquals(0, quiet(model, "tla out"));
		assertEquals(List.of("Inv.cfg", "Inv.tla", VERDICT), files(cwd, "out"));
		assertGenerated(cwd, "Inv");
	}

	@Test
	void G4_withoutQuietARunWithoutCheckExitsZeroAndWritesTheSameFiles() throws IOException {
		Path fire = stage("fire");
		Run loudFire = UseShell.run(fire.getParent(), Optional.of(fire), false, "tla out");
		assertEquals(0, loudFire.exit(), loudFire.transcript());
		assertEquals(List.of("Fire.cfg", "Fire.tla", VERDICT), files(fire.getParent(), "out"));
		assertGenerated(fire.getParent(), "Fire");
		Path inv = stage("inv");
		Run loudInv = UseShell.run(inv.getParent(), Optional.of(inv), false, "tla out");
		assertEquals(0, loudInv.exit(), loudInv.transcript());
		assertEquals(List.of("Inv.cfg", "Inv.tla", VERDICT), files(inv.getParent(), "out"));
		assertGenerated(inv.getParent(), "Inv");
	}

	@Test
	void K1_aPassingCheckKeepsItsPassVerdictAndAddsTheSliceAndTheNeverEnabledList() throws IOException {
		Path model = stage("fire");
		Path cwd = model.getParent();
		assertEquals(0, quiet(model, check()));
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "distinct_states", "initial_states", "actions"), topKeys(verdict));
		assertEquals(List.of("schema", "model", "outcome", "exit_status", "distinct_states", "initial_states", "actions", "slice", "never_enabled"), keys(verdict));
		assertEquals("pass", verdict.get("outcome"));
		assertEquals(5L, verdict.get("distinct_states"));
		assertEquals(List.of("Counter_new", "Counter_tick"), verdict.get("actions"));
		assertEquals(List.of(), verdict.get("never_enabled"));
	}

	@Test
	void K2_aModelWithARealAttributeAndAnUntranslatableOperationIsAGeneratedPartialSliceWithBothRemovals() throws IOException {
		Path model = stage("refused");
		Path cwd = model.getParent();
		assertEquals(3, quiet(model, "tla out"));
		assertTrue(files(cwd, "out").stream().anyMatch(n -> n.endsWith(".tla")) && files(cwd, "out").contains(VERDICT), files(cwd, "out").toString());
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals("generated_partial", verdict.get("outcome"));
		assertEquals(3L, verdict.get("exit_status"));
		assertFalse(verdict.containsKey("refusals"), verdict.toString());
		assertEquals(List.of("A::r:REAL_TYPE", "A::bump:UNKNOWN_OPERATION"), removedWithCode(verdict));
	}

	@Test
	void K3_aHandWrittenSpecIsKeptAndTheRunIsRefusedWithOutputNotGenerated() throws IOException {
		Path model = stage("fire");
		Path cwd = model.getParent();
		Files.createDirectories(cwd.resolve("out"));
		String hand = "---- MODULE Fire ----\n\\* written by hand\n====\n";
		Files.writeString(cwd.resolve("out").resolve("Fire.tla"), hand);
		assertEquals(4, quiet(model, "tla out"));
		assertEquals(hand, Files.readString(cwd.resolve("out").resolve("Fire.tla")));
		Map<String, Object> verdict = verdict(cwd, "out");
		assertEquals("refused", verdict.get("outcome"));
		assertEquals(4L, verdict.get("exit_status"));
		assertEquals(List.of("OUTPUT_NOT_GENERATED"), refusals(verdict).stream().map(r -> r.get("code")).toList());
		assertEquals(List.of("out/Fire.tla"), refusals(verdict).stream().map(r -> r.get("site")).toList());
	}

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

	private static final String USAGE_LINE = "Error: tla: TLA_USAGE %s: usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>";

	/** A working folder with inv.use, after a passing run of fire.use into each folder. Returns inv.use. */
	private static Path stagePass(String... folders) throws IOException {
		Path fire = stage("fire");
		Path cwd = fire.getParent();
		for (String folder : folders) {
			assertEquals(0, quiet(fire, "tla -check -tlc " + Env.tlcJar() + " " + folder));
			assertEquals("pass", verdict(cwd, folder).get("outcome"));
		}
		return Files.writeString(cwd.resolve("inv.use"), Env.resource("verdict/inv.use"));
	}

	@Test
	void C1_aBoundThatIsNotAnIntegerExitsFourAndDeletesTheStalePassVerdict() throws IOException {
		Path inv = stagePass("out");
		Path cwd = inv.getParent();
		assertEquals(4, quiet(inv, "tla -check -timeout 5s -tlc " + Env.tlcJar() + " out"));
		assertEquals(List.of("Fire.cfg", "Fire.tla"), files(cwd, "out"));
	}

	@Test
	void C2_anUnknownOptionExitsFourAndDeletesTheStalePassVerdict() throws IOException {
		Path inv = stagePass("out");
		Path cwd = inv.getParent();
		assertEquals(4, quiet(inv, "tla -bogus out"));
		assertEquals(List.of("Fire.cfg", "Fire.tla"), files(cwd, "out"));
	}

	@Test
	void C3_twoFoldersOnTheLineLoseTheirStalePassVerdicts() throws IOException {
		Path inv = stagePass("out", "other");
		Path cwd = inv.getParent();
		assertEquals(4, quiet(inv, "tla out other"));
		assertEquals(List.of("Fire.cfg", "Fire.tla"), files(cwd, "out"));
		assertEquals(List.of("Fire.cfg", "Fire.tla"), files(cwd, "other"));
	}

	@Test
	void C4_aTimeoutWithoutABoundDeletesTheStalePassVerdictOfTheFolderItTookAsTheBound() throws IOException {
		Path inv = stagePass("out");
		Path cwd = inv.getParent();
		assertEquals(4, quiet(inv, "tla -check -timeout out"));
		assertEquals(List.of("Fire.cfg", "Fire.tla"), files(cwd, "out"));
	}

	@Test
	void C5_aLineWithNoFolderExitsFourAndKeepsTheVerdictOfTheFolderItNeverNamed() throws IOException {
		Path inv = stagePass("out");
		Path cwd = inv.getParent();
		String line = "tla -check -tlc " + Env.tlcJar();
		assertEquals(4, quiet(inv, line));
		assertEquals(List.of("Fire.cfg", "Fire.tla", VERDICT), files(cwd, "out"));
		assertEquals("pass", verdict(cwd, "out").get("outcome"));
		Run loud = UseShell.run(cwd, Optional.of(inv), false, line);
		assertEquals(List.of(USAGE_LINE.formatted("no output folder")), consoleErrors(loud), loud.transcript());
	}

	@Test
	void C6_aUsageErrorWithNoStaleFileCreatesNoFolderAndWritesNoFile() {
		Path inv = stage("inv");
		Path cwd = inv.getParent();
		assertEquals(4, quiet(inv, "tla -bogus out"));
		assertEquals(List.of(), files(cwd, "out"));
		assertFalse(Files.exists(cwd.resolve("out")), "no folder is created by a usage error");
	}

	@Test
	void C7_aVerdictFileThatCannotBeDeletedAddsAnOutputUnwritableRefusalAfterTheUsageOne() throws IOException {
		Path inv = stage("inv");
		Path cwd = inv.getParent();
		Files.createDirectories(cwd.resolve("out").resolve(VERDICT).resolve("x"));
		assertEquals(4, quiet(inv, "tla -bogus out"));
		assertTrue(Files.isDirectory(cwd.resolve("out").resolve(VERDICT).resolve("x")), "the folder named like the verdict file is kept");
		Run loud = UseShell.run(cwd, Optional.of(inv), false, "tla -bogus out");
		assertEquals(List.of(USAGE_LINE.formatted("unknown option -bogus"), "Error: tla: OUTPUT_UNWRITABLE out: output directory cannot be written"), consoleErrors(loud),
				loud.transcript());
	}

	@Test
	void C8_aValidCheckAfterAStalePassStillExitsTwelveWithAnInvariantViolatedVerdict() throws IOException {
		Path inv = stagePass("out");
		Path cwd = inv.getParent();
		assertEquals(12, quiet(inv, check()));
		assertEquals("invariant_violated", verdict(cwd, "out").get("outcome"));
	}

	@Test
	void C9_aValidPassingCheckStillExitsZeroWithAPassVerdict() throws IOException {
		Path fire = stage("fire");
		assertEquals(0, quiet(fire, check()));
		assertEquals("pass", verdict(fire.getParent(), "out").get("outcome"));
	}
}
