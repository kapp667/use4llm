package org.tzi.use.tla.tlc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Edge;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.StateGraph;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Specs;
import org.tzi.use.tla.support.UseShell;

/** Claims S11 to S20. Needs the pinned tla2tools.jar from the system property tla.tlc.jar. */
class TlcRunnerTest {
	private static final TlcRunOptions OPTIONS = new TlcRunOptions(false, 120);
	private static final String PINNED = "df7cef5d37bcca879817424c001696e07fd094d68a72690449af3045fd972469";

	private static void assertNoLeftovers(Path dir, SpecFiles files) throws IOException {
		try (Stream<Path> s = Files.list(dir)) {
			List<Path> names = s.sorted().toList();
			assertEquals(List.of(files.cfg(), files.main()).stream().sorted().toList(), names, "TLC must leave no metadir or dump in " + dir);
		}
	}

	@Test
	void S11_anEmptyInitialStateSetIsRefusedAsVacuous() {
		Path dir = Env.tempDir("s11");
		SpecFiles files = Specs.fromResource(dir, "Empty");
		Out.assertRefused(TlcRunner.check(files, Env.tlcJar(), OPTIONS), RefusalCode.VACUOUS_RUN, "Empty");
	}

	@Test
	void S12_aOneStateSpecEndsWithNoErrorAndNoWarning() throws IOException {
		Path dir = Env.tempDir("s12");
		SpecFiles files = Specs.fromResource(dir, "OneState");
		TlcVerdict verdict = Out.ok(TlcRunner.check(files, Env.tlcJar(), OPTIONS));
		assertEquals(new NoError(1, 1, Optional.empty()), verdict);
		assertNoLeftovers(dir, files);
	}

	@Test
	void S13_aViolatedInvariantGivesItsNameAndTheOneStateTrace() {
		Path dir = Env.tempDir("s13");
		TlcVerdict verdict = Out.ok(TlcRunner.check(Specs.fromResource(dir, "Violated"), Env.tlcJar(), OPTIONS));
		InvariantViolated violated = (InvariantViolated) verdict;
		assertEquals("Inv", violated.name());
		assertEquals(1, violated.trace().size());
		assertEquals("0", violated.trace().get(0).values().get("x"));
	}

	@Test
	void S14_aMissingJarAndAChangedJarAreBothRefused() throws IOException {
		Path dir = Env.tempDir("s14");
		SpecFiles files = Specs.fromResource(dir, "OneState");
		Path missing = dir.resolve("nope").resolve("tla2tools.jar");
		Out.assertRefused(TlcRunner.check(files, missing, OPTIONS), RefusalCode.TLC_JAR_MISMATCH, missing.toString());
		byte[] bytes = Files.readAllBytes(Env.tlcJar());
		bytes[bytes.length / 2] ^= 1;
		Path changed = Files.write(Env.tempDir("s14j").resolve("tla2tools.jar"), bytes);
		Out.assertRefused(TlcRunner.check(files, changed, OPTIONS), RefusalCode.TLC_JAR_MISMATCH, changed.toString());
		assertTrue(Out.onlyRefusal(TlcRunner.check(files, missing, OPTIONS)).message().contains(PINNED));
	}

	@Test
	void S15_filesWithTwoDigestsAreRefusedAsMixed() {
		Path dir = Env.tempDir("s15");
		SpecFiles files = Specs.files(dir, "OneState", Env.resource("tlc/OneState.tla"), Env.resource("tlc/OneState.cfg"),
				"a".repeat(64), "b".repeat(64));
		Out.assertRefused(TlcRunner.check(files, Env.tlcJar(), OPTIONS), RefusalCode.OUTPUT_MIXED, "OneState");
	}

	private static String message(int code, int level, String text) {
		return "@!@!@STARTMSG " + code + ":" + level + " @!@!@\n" + text + "\n@!@!@ENDMSG " + code + " @!@!@\n";
	}

	@Test
	void S16_aKnownSuccessTranscriptParsesAndAnUnknownCodeIsRefused() {
		String ok = message(2190, 0, "Finished computing initial states: 1 distinct state generated.")
				+ message(2199, 0, "1 states generated, 1 distinct states found, 0 states left on queue.")
				+ message(2193, 0, "Model checking completed. No error has been found.");
		assertEquals(new NoError(1, 1, Optional.empty()), Out.ok(TlcRunner.parse(ok, "OneState")));
		Out.assertRefused(TlcRunner.parse(ok + message(9999, 0, "a message nobody knows"), "OneState"),
				RefusalCode.TLC_OUTPUT_UNKNOWN, "OneState");
		assertTrue(Out.onlyRefusal(TlcRunner.parse(ok + message(9999, 0, "a message nobody knows"), "OneState")).message()
				.contains("9999"));
	}

	@Test
	void S16_aLevelThreeMessageOfAKnownCodeIsAWarningRefusal() {
		String text = message(2401, 3, "Please run the Java VM with -XX:+UseParallelGC") + message(2193, 0, "Model checking completed. No error has been found.");
		Out.assertRefused(TlcRunner.parse(text, "OneState"), RefusalCode.TLC_WARNING, "OneState");
	}

	@Test
	void S17_theCommandLineHoldsTheFixedFlagsAndNeverDeadlock() {
		Path dir = Env.tempDir("s17");
		SpecFiles files = Specs.fromResource(dir, "OneState");
		Path metadir = dir.resolve("meta");
		for (TlcRunOptions options : List.of(OPTIONS, new TlcRunOptions(true, 60))) {
			List<String> cmd = TlcRunner.commandLine(files, Env.tlcJar(), metadir, options);
			assertTrue(cmd.contains("-XX:+UseParallelGC"), cmd.toString());
			assertTrue(cmd.contains("-tool"), cmd.toString());
			assertEquals("1", cmd.get(cmd.indexOf("-workers") + 1));
			assertEquals(metadir.toString(), cmd.get(cmd.indexOf("-metadir") + 1));
			assertFalse(cmd.contains("-deadlock"), cmd.toString());
			assertEquals(options.dumpGraph(), cmd.contains("-dump"), cmd.toString());
			assertTmpdirFlagInside(cmd, metadir);
		}
	}

	/** TLC's own temporary folder goes into the work folder that check deletes, by a flag ahead of the main class. */
	private static void assertTmpdirFlagInside(List<String> cmd, Path workFolder) {
		List<String> flags = cmd.stream().filter(a -> a.startsWith("-Djava.io.tmpdir=")).toList();
		assertEquals(1, flags.size(), cmd.toString());
		Path folder = Path.of(flags.get(0).substring("-Djava.io.tmpdir=".length()));
		assertTrue(folder.startsWith(workFolder), "the flag must point inside " + workFolder + ": " + cmd);
		assertTrue(cmd.indexOf(flags.get(0)) < cmd.indexOf("tlc2.TLC"), "the flag must come before tlc2.TLC: " + cmd);
	}

	private static Set<String> names(Path folder, String prefix) throws IOException {
		try (Stream<Path> s = Files.list(folder)) {
			return s.map(p -> p.getFileName().toString()).filter(n -> n.startsWith(prefix)).collect(Collectors.toCollection(TreeSet::new));
		}
	}

	/**
	 * Fails when a name with the prefix is in the folder now that was not there before. Another test JVM of the same
	 * build shares the folder and may hold a work folder for a moment, so a new name gets a few seconds to go. A leftover
	 * stays.
	 */
	private static void assertNoNewNames(Path folder, String prefix, Set<String> before) throws IOException, InterruptedException {
		Set<String> added = Set.of();
		for (int i = 0; i < 40; i++) {
			added = new TreeSet<>(names(folder, prefix));
			added.removeAll(before);
			if (added.isEmpty()) {
				return;
			}
			Thread.sleep(500);
		}
		assertEquals(Set.of(), added, "a " + prefix + "* folder was left in " + folder);
	}

	/**
	 * S18 and S19 compare snapshots of a shared folder. A concurrent run, on this machine, of a build that still leaks
	 * into /tmp can add a name and fail them falsely. CI runs one build per runner.
	 */
	private static Path defaultTemporaryFolder() {
		Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().startsWith("linux"), "needs the Linux /tmp");
		Path tmp = Path.of("/tmp");
		Assumptions.assumeTrue(Files.isDirectory(tmp), "needs /tmp");
		return tmp;
	}

	@Test
	void S18_aRunLeavesNoTlcFolderInTheDefaultTemporaryFolder() throws IOException, InterruptedException {
		Path tmp = defaultTemporaryFolder();
		SpecFiles files = Specs.fromResource(Env.tempDir("s18"), "OneState");
		Set<String> before = names(tmp, "tlc-");
		TlcVerdict verdict = Out.ok(TlcRunner.check(files, Env.tlcJar(), OPTIONS));
		assertEquals(new NoError(1, 1, Optional.empty()), verdict);
		assertNoNewNames(tmp, "tlc-", before);
	}

	@Test
	void S19_aRunWithTheGraphDumpLeavesNoTlcFolderInTheDefaultTemporaryFolder() throws IOException, InterruptedException {
		Path tmp = defaultTemporaryFolder();
		SpecFiles files = Specs.fromResource(Env.tempDir("s19"), "Violated");
		Set<String> before = names(tmp, "tlc-");
		TlcVerdict verdict = Out.ok(TlcRunner.check(files, Env.tlcJar(), new TlcRunOptions(true, 60)));
		assertEquals("Inv", ((InvariantViolated) verdict).name());
		assertNoNewNames(tmp, "tlc-", before);
	}

	@Test
	void S20_aRunLeavesNothingInThisJvmsTemporaryFolder() throws IOException, InterruptedException {
		Path tmp = Path.of(System.getProperty("java.io.tmpdir"));
		SpecFiles files = Specs.fromResource(Env.tempDir("s20"), "OneState");
		Set<String> beforeWork = names(tmp, "tla-tlc");
		Set<String> beforeTlc = names(tmp, "tlc-");
		Out.ok(TlcRunner.check(files, Env.tlcJar(), OPTIONS));
		assertNoNewNames(tmp, "tla-tlc", beforeWork);
		assertNoNewNames(tmp, "tlc-", beforeTlc);
	}

	/** The files that {@code tla out} writes for the lock model, which has a refinement: Locked.tla, LockedAtomic.tla and Locked.cfg. */
	private static SpecFiles lockedFiles(String prefix) throws IOException {
		Path cwd = Env.tempDir(prefix);
		Path model = Files.writeString(cwd.resolve("locked.use"), Env.resource("models/u9c-locked.use"));
		var run = UseShell.run(cwd, Optional.of(model), false, "tla out");
		assertTrue(run.matching("tla: ").stream().allMatch(l -> l.contains("tla: slice ")), "the slice line is the only plugin line:\n" + run.transcript());
		return new SpecFiles(cwd.resolve("out/Locked.tla"), Optional.of(cwd.resolve("out/LockedAtomic.tla")), cwd.resolve("out/Locked.cfg"));
	}

	/** Replaces the Next line of a module and keeps its header line, so that only the body changes. */
	private static void editNext(Path module) throws IOException {
		List<String> lines = Files.readAllLines(module);
		assertTrue(lines.get(0).startsWith("\\* Generated by the USE TLA+ plugin from Locked, digest "), lines.get(0));
		List<String> edited = lines.stream().map(l -> l.startsWith("Next ==") ? "Next == FALSE" : l).toList();
		assertTrue(!edited.equals(lines), "the module has a Next line to edit: " + module);
		Files.write(module, edited);
	}

	private static List<byte[]> contents(SpecFiles files) throws IOException {
		List<byte[]> all = new java.util.ArrayList<>();
		for (Path p : List.of(files.main(), files.atomic().orElseThrow(), files.cfg())) {
			all.add(Files.readAllBytes(p));
		}
		return all;
	}

	private static void assertRefusedAsMixedAndUntouched(SpecFiles files) throws IOException {
		List<byte[]> before = contents(files);
		Out.assertRefused(TlcRunner.check(files, Env.tlcJar(), OPTIONS), RefusalCode.OUTPUT_MIXED, "Locked");
		List<byte[]> after = contents(files);
		for (int i = 0; i < before.size(); i++) {
			assertTrue(java.util.Arrays.equals(before.get(i), after.get(i)), "the refused check leaves file " + i + " as it was");
		}
	}

	@Test
	void U14_S7_anEditedAtomicModuleWithItsHeaderKeptIsRefusedAsMixed() throws IOException {
		SpecFiles files = lockedFiles("u14s7");
		assertTrue(Out.ok(TlcRunner.check(files, Env.tlcJar(), OPTIONS)) instanceof NoError, "the files as written pass");
		editNext(files.atomic().orElseThrow());
		assertRefusedAsMixedAndUntouched(files);
	}

	@Test
	void U14_S8_anEditedMainModuleWithItsHeaderKeptIsRefusedAsMixed() throws IOException {
		SpecFiles files = lockedFiles("u14s8");
		editNext(files.main());
		assertRefusedAsMixedAndUntouched(files);
	}

	/** TLC's initial-state count, not its generated-state count, is what a NoError reports as {@code initial}. */
	@Test
	void U14_S6_theThirdCountOfANoErrorIsTheInitialStateCountOfALoopingModel() throws IOException {
		SpecFiles files = lockedFiles("u14s6");
		TlcVerdict verdict = Out.ok(TlcRunner.check(files, Env.tlcJar(), OPTIONS));
		assertEquals("NoError[distinct=17, initial=1, graph=Optional.empty]", verdict.toString());
		assertEquals(List.of("distinct", "initial", "graph"), java.util.Arrays.stream(NoError.class.getRecordComponents()).map(c -> c.getName()).toList());
	}

	// U16: the labelled graph, and a state label too long for a regular expression to recurse over.

	@Test
	void C13_theGraphOfARunLabelsEveryEdgeWithTheActionThatTookIt() throws IOException {
		Path cwd = Env.tempDir("u16-c13");
		Path model = Files.writeString(cwd.resolve("slice.use"), Env.resource("models/u16-slice.use"));
		UseShell.run(cwd, Optional.of(model), false, "tla out");
		SpecFiles files = new SpecFiles(cwd.resolve("out/Slice.tla"), Optional.empty(), cwd.resolve("out/Slice.cfg"));
		NoError verdict = (NoError) Out.ok(TlcRunner.check(files, Env.tlcJar(), new TlcRunOptions(true, 120)));
		StateGraph graph = verdict.graph().orElseThrow(() -> new AssertionError("a run with the dump has a graph"));
		assertEquals(5, graph.states().size());
		assertEquals(4, graph.edges().size());
		assertTrue(graph.edges().stream().map(Edge::action).allMatch(a -> a.equals("Counter_new") || a.equals("Counter_tick")), graph.edges().toString());
		assertEquals(Map.of("Counter_new", 1L, "Counter_tick", 3L), graph.edgesPerAction());
	}

	@Test
	void C14_aStateLabelOfOneHundredThousandCharactersIsReadWithoutOverflowingTheStack() {
		String entry = "(\\\"a\\\" :> 1) @@ ";
		String label = "/\\\\ f = " + entry.repeat(100_000 / entry.length());
		assertTrue(label.length() >= 99_000, "the label is long: " + label.length());
		String dot = "strict digraph DiskGraph {\n1 [label=\"" + label + "\",style = filled]\n}\n";
		StateGraph graph = TlcRunner.readGraph(dot);
		assertEquals(1, graph.states().size());
	}
}
