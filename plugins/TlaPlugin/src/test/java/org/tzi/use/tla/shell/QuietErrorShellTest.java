package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tzi.use.tla.shell.CounterModel.counter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;

/**
 * Claims PS-9 and PS-10, in the real USE shell: a quiet run prints the plugin's error lines, and nothing else, on stderr,
 * and the message for unset constants fits a refused constants command.
 */
class QuietErrorShellTest {
	private static final String UNSET = "tla: CONSTANTS_UNSET M: constants without values: K. "
			+ "Set them with the constants command, which sets none when it reports an error";

	/** A quiet run with its two streams kept apart, without the lines of the JVM itself. */
	private record Quiet(int exit, List<String> out, List<String> err) {
		String describe() {
			return "exit " + exit + "\nstdout " + out + "\nstderr " + err;
		}
	}

	private static List<String> lines(Path file) throws IOException {
		return Files.readString(file, StandardCharsets.UTF_8).lines().filter(l -> !l.startsWith("Picked up") && !l.startsWith("WARNING: java.io.tmpdir")).toList();
	}

	private static Quiet quiet(Path cwd, String model, List<String> flags, String... commands) throws IOException, InterruptedException {
		PluginBatch.write(cwd.resolve("model.use"), model);
		PluginBatch.write(cwd.resolve("run.cmd"), String.join("\n", commands) + "\n");
		List<String> command = Env.java();
		command.addAll(flags);
		command.addAll(List.of("-jar", Env.useHome().resolve("lib/use-gui.jar").toString(), "-H=" + Env.useHome(), "-nogui", "-nr", "-q",
				"model.use", "run.cmd"));
		Path out = cwd.resolve("stdout");
		Path err = cwd.resolve("stderr");
		Process p = new ProcessBuilder(command).directory(cwd.toFile()).redirectOutput(out.toFile()).redirectError(err.toFile()).start();
		if (!p.waitFor(120, TimeUnit.SECONDS)) {
			p.destroyForcibly();
			throw new AssertionError("USE did not end in 120 seconds");
		}
		return new Quiet(p.exitValue(), lines(out), lines(err));
	}

	private static Quiet quiet(String model, String... commands) throws IOException, InterruptedException {
		return quiet(Env.tempDir("quiet"), model, List.of(), commands);
	}

	private static String check() {
		return "tla -check -tlc " + Env.tlcJar() + " out";
	}

	private static void assertQuiet(Quiet run, int status, String... errorLines) {
		assertAll(run.describe(),
				() -> assertEquals(status, run.exit(), "exit status"),
				() -> assertEquals(List.of(), run.out(), "stdout"),
				() -> assertEquals(List.of(errorLines).stream().map(l -> "Error: " + l).toList(), run.err(), "stderr"));
	}

	private static String real() {
		return counter().add("done", "@Monitor(x=\"1\")").attributes("r : Real init: 0.0").text();
	}

	@Test
	void PS9_aRefusalIsOnStderr() throws Exception {
		assertQuiet(quiet(counter().put("done", "@tla(property=\"sometimes\")").text(), "tla out"), 4,
				"tla: SETTING_BAD_VALUE C::done: @tla key 'property' has the value 'sometimes', expected \"always\", \"eventually\" or \"infinitelyOften\"");
	}

	@Test
	void PS9_aUsageErrorIsOnStderr() throws Exception {
		Quiet run = quiet(counter().text(), "tla -bogus out");
		assertEquals(4, run.exit(), run.describe());
		assertEquals(List.of(), run.out(), run.describe());
		assertEquals(1, run.err().size(), run.describe());
		assertTrue(run.err().get(0).startsWith("Error: tla: TLA_USAGE "), run.describe());
	}

	@Test
	void PS9_aViolationIsOnStderr() throws Exception {
		assertQuiet(quiet(counter().invariant("inv low: self.n <= 1").text(), check()), 12, "tla: INVARIANT_VIOLATED low after 2 steps");
	}

	@Test
	void PS9_aPartialPassIsOnStderrAndThePlainLinesStayHidden() throws Exception {
		assertQuiet(quiet(real(), check()), 3, "tla: PARTIAL_PASS the run did not cover C::r");
	}

	@Test
	void PS9_aPartialGenerationIsOnStderr() throws Exception {
		assertQuiet(quiet(real(), "tla out"), 3, "tla: GENERATED_PARTIAL the spec leaves out C::r");
	}

	@Test
	void PS9_anInternalErrorIsOnStderrAndTheDeletedLinesStayHidden() throws Exception {
		Path cwd = Env.tempDir("quiet-internal");
		Quiet run = quiet(cwd, counter().text(), List.of("-Djava.io.tmpdir=" + cwd.resolve("no-such-folder")), check());
		assertEquals(2, run.exit(), run.describe());
		assertEquals(List.of(), run.out(), run.describe());
		assertEquals(1, run.err().size(), run.describe());
		assertTrue(run.err().get(0).startsWith("Error: tla: INTERNAL_ERROR tlc: java.io.UncheckedIOException: "), run.describe());
	}

	@Test
	void PS9_bothLinesOfAScriptPrintAndUsesOwnLinesStayHiddenAfterThem() throws Exception {
		// The state that the script leaves breaks invariant ok, so the final check of USE has something to say.
		Quiet run = quiet(counter().invariant("inv low: self.n <= 1").text(),
				check(),
				"!create x : NoSuchClass",
				"tla -check -tlc no.jar second",
				"!create y : C",
				"!set y.n := -1",
				"check");
		assertEquals(2, run.exit(), run.describe());
		assertEquals(List.of(), run.out(), run.describe());
		assertEquals(2, run.err().size(), run.describe());
		assertEquals("Error: tla: INVARIANT_VIOLATED low after 2 steps", run.err().get(0), run.describe());
		assertTrue(run.err().get(1).startsWith("Error: tla: TLC_JAR_MISMATCH "), run.describe());
	}

	@Test
	void PS9_aQuietPassPrintsNothing() throws Exception {
		assertQuiet(quiet(counter().add("done", "@Monitor(x=\"1\")").text(), check()), 0);
	}

	private static String constants() {
		return counter().text().replace("model M\n", "model M\nconstants K : Integer\nassume Pos: K > 0\n");
	}

	@Test
	void PS10_theMessageSaysThatARefusedConstantsCommandSetsNone() throws Exception {
		Quiet run = quiet(constants(), "constants K = 0", check());
		assertEquals(List.of("Error: " + UNSET), run.err(), run.describe());
	}

	@Test
	void PS10_aRefusedConstantsCommandStillGivesStatus2AndARefusedVerdict() throws Exception {
		Path cwd = Env.tempDir("quiet-constants");
		Quiet run = quiet(cwd, constants(), List.of(), "constants K = 0", check());
		assertEquals(2, run.exit(), run.describe());
		Map<String, Object> verdict = PluginBatch.verdict(cwd.resolve("out"));
		assertEquals("refused", verdict.get("outcome"), verdict.toString());
		assertEquals(4L, verdict.get("exit_status"), verdict.toString());
	}

	@Test
	void PS10_anAcceptedConstantsCommandLetsTheRunPass() throws Exception {
		assertQuiet(quiet(constants(), "constants K = 1", check()), 0);
	}
}
