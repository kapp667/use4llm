package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tzi.use.tla.shell.CounterModel.counter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * Claims PS-7, PS-8 and PS-12, in the real USE shell: the words of the tla line. A relative -tlc path works, a usage
 * error names the wrong word, and -check with no -tlc says so.
 */
class TlaLineWordsShellTest {
	private static final String USAGE = "usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] [-expect <file>] <outDir>";
	private static final String STALE = "{\"outcome\":\"pass\"}\n";

	/** The lines that are usage errors: the words after tla, then the reason. JAR stands for the pinned TLC jar. */
	private static final String[][] ERRORS = {
			{ "-chekc out", "unknown option -chekc" },
			{ "-timeout abc out", "-timeout abc is not an integer of at least 1" },
			{ "-timeout 0 out", "-timeout 0 is not an integer of at least 1" },
			{ "-check", "no output folder" },
			{ "", "no output folder" },
			{ "out other", "second output folder other" },
			{ "-check out -tlc", "-tlc without a value" },
			{ "-check -tlc JAR -expect nope.txt out", "-expect nope.txt cannot be read" },
			{ "-expect e.txt out", "-expect without -check" },
			{ "-tlc -check out", "-tlc followed by -check, not by a value" } };

	/** One process for the relative paths, and one for the usage errors. */
	private static Path paths;
	private static Run pathsRun;
	private static Path errors;
	private static Run errorsRun;

	private static Path folder(String prefix) throws IOException {
		// The JVM that USE runs in sees its own folder with symbolic links resolved.
		return Env.tempDir(prefix).toRealPath();
	}

	private static String line(String words) {
		return words.isEmpty() ? "tla" : "tla " + words.replace("JAR", Env.tlcJar().toString());
	}

	private static Path copyJar(Path target) throws IOException {
		Files.createDirectories(target.getParent());
		return Files.copy(Env.tlcJar(), target);
	}

	@BeforeAll
	static void run() throws IOException {
		paths = folder("line-paths");
		copyJar(paths.resolve("rel.jar"));
		copyJar(paths.resolve("a b").resolve("t.jar"));
		PluginBatch.write(paths.resolve("bad.jar"), "not the TLC jar\n");
		PluginBatch.write(paths.resolve("ex/e.txt"), "C::r\n");
		// The model's folder is not the folder USE starts in.
		Path model = PluginBatch.write(paths.resolve("models/counter.use"), counter().text());
		Path real = PluginBatch.write(paths.resolve("models/real.use"), counter().attributes("r : Real init: 0.0").text());
		pathsRun = UseShell.run(paths, Optional.of(model), false,
				"tla -check -tlc rel.jar relative",
				"tla -check -tlc \"a b/t.jar\" spaced",
				"tla -check -tlc no.jar missing",
				"tla -check -tlc bad.jar wrong",
				"tla -check absent",
				"tla without",
				"tla -timeout 5 bounded",
				"open " + real,
				"tla -check -tlc " + Env.tlcJar() + " -expect ex/e.txt x/y/out");

		errors = folder("line-errors");
		PluginBatch.write(errors.resolve("e.txt"), "");
		Path counter = PluginBatch.write(errors.resolve("counter.use"), counter().text());
		List<String> commands = new ArrayList<>();
		for (String[] error : ERRORS) {
			commands.add(line(error[0]));
		}
		commands.add("tla -check out -timeout");
		commands.add("tla -check out -expect");
		errorsRun = UseShell.run(errors, Optional.of(counter), false, commands.toArray(String[]::new));
	}

	/** The plugin lines that follow the echo of one command of a run. */
	private static List<String> after(Run run, String command) {
		List<String> lines = run.lines();
		int at = 0;
		while (at < lines.size() && !lines.get(at).endsWith("> " + command)) {
			at++;
		}
		assertTrue(at < lines.size(), "no echo of " + command + ":\n" + run.transcript());
		int end = at + 1;
		while (end < lines.size() && !lines.get(end).contains(".cmd> ")) {
			end++;
		}
		return PluginBatch.pluginLines(lines.subList(at + 1, end));
	}

	private static Map<String, Object> verdict(String out) {
		return PluginBatch.verdict(paths.resolve(out));
	}

	@ParameterizedTest
	@CsvSource({ "relative", "spaced" })
	void PS7_aRelativeTlcPathGivesTheVerdictOfTheAbsolutePath(String out) {
		assertEquals("pass", verdict(out).get("outcome"), pathsRun.transcript());
		assertEquals(0L, verdict(out).get("exit_status"), pathsRun.transcript());
	}

	@ParameterizedTest
	@CsvSource({ "no.jar,missing", "bad.jar,wrong" })
	void PS7_aRefusedRelativeJarIsNamedByItsAbsolutePath(String jar, String out) {
		assertEquals(List.of("tla: TLC_JAR_MISMATCH " + paths.resolve(jar) + ": " + RefusalCode.TLC_JAR_MISMATCH.format()),
				after(pathsRun, "tla -check -tlc " + jar + " " + out).stream().filter(l -> l.startsWith("tla: TLC_")).toList(),
				pathsRun.transcript());
		assertEquals("refused", verdict(out).get("outcome"), pathsRun.transcript());
	}

	@Test
	void PS7_aRelativeExpectFileAndOutputFolderStillResolveAgainstTheSameFolder() {
		assertEquals("pass", verdict("x/y/out").get("outcome"), pathsRun.transcript());
		assertEquals(List.of(), verdict("x/y/out").get("expected_translated"), pathsRun.transcript());
	}

	private static void assertQuietRun(String words, int status) throws IOException {
		Path cwd = folder("line-quiet");
		copyJar(cwd.resolve("rel.jar"));
		Path model = PluginBatch.write(cwd.resolve("counter.use"), counter().text());
		Run run = UseShell.run(cwd, Optional.of(model), true, "tla " + words);
		assertEquals(status, run.exit(), run.transcript());
	}

	@Test
	void PS7_aQuietCheckWithARelativeJarPasses() throws IOException {
		assertQuietRun("-check -tlc rel.jar out", 0);
	}

	@Test
	void PS8_aUsageErrorNamesTheWrongWord() {
		List<String> expected = new ArrayList<>();
		List<String> actual = new ArrayList<>();
		for (String[] error : ERRORS) {
			expected.add(line(error[0]) + " => [tla: TLA_USAGE " + error[1] + ": " + USAGE + "]");
			actual.add(line(error[0]) + " => " + after(errorsRun, line(error[0])));
		}
		assertEquals(String.join("\n", expected), String.join("\n", actual));
	}

	@ParameterizedTest
	@CsvSource({ "-timeout", "-expect" })
	void PS8_anyOptionWithNoValueIsNamed(String option) {
		List<String> lines = after(errorsRun, "tla -check out " + option);
		assertEquals(1, lines.size(), errorsRun.transcript());
		assertTrue(lines.get(0).startsWith("tla: TLA_USAGE " + option + " "), lines.get(0));
		assertTrue(lines.get(0).endsWith(": " + USAGE), lines.get(0));
	}

	@Test
	void PS8_noUsageErrorCreatesAFolder() {
		for (String name : List.of("out", "other")) {
			assertFalse(Files.exists(errors.resolve(name)), name + " was created:\n" + errorsRun.transcript());
		}
	}

	/** A quiet run of one line in a folder where each named folder holds a verdict of an earlier run. */
	private static void assertStaleVerdictsDeleted(String words, String... folders) throws IOException {
		Path cwd = folder("line-stale");
		PluginBatch.write(cwd.resolve("e.txt"), "");
		for (String name : folders) {
			PluginBatch.write(cwd.resolve(name).resolve("tla-verdict.json"), STALE);
		}
		Path model = PluginBatch.write(cwd.resolve("counter.use"), counter().text());
		Run run = UseShell.run(cwd, Optional.of(model), true, line(words));
		List<String> left = java.util.Arrays.stream(folders).filter(f -> Files.exists(cwd.resolve(f).resolve("tla-verdict.json"))).toList();
		assertAll(line(words),
				() -> assertEquals(4, run.exit(), run.transcript()),
				() -> assertEquals(List.of(), left, "folders that keep a verdict file"));
	}

	@ParameterizedTest
	@CsvSource(delimiter = '|', value = {
			"-chekc out",
			"-timeout abc out",
			"-timeout 0 out",
			"-check out -tlc",
			"-check -tlc JAR -expect nope.txt out",
			"-expect e.txt out" })
	void PS8_aUsageErrorEndsAQuietRunWith4AndDeletesTheStaleVerdict(String words) throws IOException {
		assertStaleVerdictsDeleted(words, "out");
	}

	@Test
	void PS8_aSecondOutputFolderDeletesTheStaleVerdictOfBoth() throws IOException {
		assertStaleVerdictsDeleted("out other", "out", "other");
	}

	@Test
	void PS8_anOptionTakenAsAValueEndsAQuietRunWith4AndDeletesTheStaleVerdict() throws IOException {
		assertStaleVerdictsDeleted("-tlc -check out", "out");
	}

	@Test
	void PS12_checkWithNoTlcSaysThatNoJarWasGiven() {
		String site = "no -tlc <jar> given";
		assertEquals(List.of("tla: TLC_JAR_MISMATCH " + site + ": " + RefusalCode.TLC_JAR_MISMATCH.format()),
				after(pathsRun, "tla -check absent").stream().filter(l -> l.startsWith("tla: TLC_")).toList(), pathsRun.transcript());
		assertEquals(List.of(Map.of("code", "TLC_JAR_MISMATCH", "site", site, "message", RefusalCode.TLC_JAR_MISMATCH.format())),
				verdict("absent").get("refusals"), pathsRun.transcript());
		assertEquals(4L, verdict("absent").get("exit_status"), pathsRun.transcript());
	}

	@Test
	void PS12_noTlcJarIsNeededWithoutCheck() {
		for (String out : List.of("without", "bounded")) {
			assertEquals("generated", verdict(out).get("outcome"), pathsRun.transcript());
		}
	}

	@Test
	void PS12_aQuietCheckWithNoTlcEndsWith4() throws IOException {
		assertQuietRun("-check out", 4);
	}
}
