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
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * Claims G1 to G4 on a run without {@code -check}, K1 to K3 on the slice, a partial verdict and a hand-written spec, and
 * C1 to C9 on a usage error, which deletes the stale verdict file of each folder that the line names.
 */
class VerdictGeneratedAndUsageTest extends VerdictClaims {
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
