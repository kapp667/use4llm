package org.tzi.use.tla.tlc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Specs;

/** Claims S11 to S17. Needs the pinned tla2tools.jar from the system property tla.tlc.jar. */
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
		}
	}
}
