package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.tzi.use.main.Session;
import org.tzi.use.main.shell.Shell;
import org.tzi.use.main.shell.runtime.IPluginShellCmd;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;
import org.tzi.use.uml.mm.MElementAnnotation;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.sys.MSystem;
import org.tzi.use.util.Log;

/**
 * Every run of {@code tla} ends with an outcome, an exit status and a verdict file, also when a component throws
 * something other than a PluginError. C1 to C4 are judged by the real USE shell. C5 and C6 run the command in process,
 * because no model makes the real shell throw what they need.
 */
// C5 runs before C6: it needs the process-wide error flag of Log still clear.
@TestMethodOrder(MethodOrderer.MethodName.class)
class TlaCommandThrowableTest {
	private static final ByteArrayOutputStream CONSOLE = new ByteArrayOutputStream();

	// Log keeps the System.err it saw when the class was loaded, so load it while System.err is the capture stream.
	static {
		PrintStream original = System.err;
		System.setErr(new PrintStream(CONSOLE, true, StandardCharsets.UTF_8));
		Log.resetOutputFlag();
		System.setErr(original);
	}

	private static Path deepModel(Path cwd, String invariant) throws IOException {
		return deepModel(cwd, "", "self.n := self.n + 1", invariant);
	}

	private static Path deepModel(Path cwd, String moreAttributes, String body, String invariant) throws IOException {
		Path model = cwd.resolve("Deep.use");
		Files.writeString(model, """
				@tla(invariants="every-state")
				model Deep

				@tla(objects="1", step="new")
				class C
				attributes
				  n : Integer init: 0
				  %s
				operations
				  @tla(step="call")
				  inc()
				  begin
				    %s
				  end
				  pre below: self.n < 2
				end

				constraints
				context C
				  inv deep: %s
				""".formatted(moreAttributes, body, invariant));
		return model;
	}

	/** The plugin's console lines, without the prefixes that USE puts before them. */
	private static List<String> pluginLines(List<String> lines) {
		return lines.stream().filter(l -> l.contains("tla: ")).map(l -> l.substring(l.indexOf("tla: "))).toList();
	}

	private static Map<String, Object> verdict(Path out) throws IOException {
		return Json.object(Files.readString(out.resolve("tla-verdict.json")));
	}

	private static void assertInternalError(Map<String, Object> verdict) {
		assertEquals("Deep", verdict.get("model"), verdict.toString());
		assertEquals("internal_error", verdict.get("outcome"), verdict.toString());
		assertEquals(2L, verdict.get("exit_status"), verdict.toString());
	}

	/** The quiet run, which must exit 2 and leave only the verdict file, returned here. */
	private static Map<String, Object> quietInternalError(Path cwd, Path model, List<String> flags, String command) throws IOException {
		Run quiet = UseShell.run(cwd, Optional.of(model), true, flags, command);
		assertEquals(2, quiet.exit(), "exit status under -q\n" + quiet.transcript());
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd));
		Map<String, Object> verdict = verdict(cwd.resolve("out"));
		assertInternalError(verdict);
		return verdict;
	}

	private static Run console(Path cwd, Path model, List<String> flags, String command) {
		Run run = UseShell.run(cwd, Optional.of(model), false, flags, command);
		assertTrue(run.matching("INTERNAL ERROR in Plugin").isEmpty(), run.transcript());
		return run;
	}

	@Test
	void C1_aStackOverflowInTheReadStageIsAnInternalError() throws IOException {
		Path cwd = Env.tempDir("c1");
		Path model = deepModel(cwd, "0" + " + 0".repeat(1500) + " >= 0");
		List<String> flags = List.of("-Xss1m");
		Map<String, Object> verdict = quietInternalError(cwd, model, flags, "tla out");
		assertTrue(String.valueOf(verdict.get("message")).startsWith("java.lang.StackOverflowError"), verdict.toString());
		Run run = console(cwd, model, flags, "tla out");
		assertTrue(pluginLines(run.lines()).contains("tla: INTERNAL_ERROR read: java.lang.StackOverflowError"), run.transcript());
	}

	@Test
	void C2_anOutOfMemoryErrorInTheCoreStageIsAnInternalError() throws IOException {
		Path cwd = Env.tempDir("c2");
		// Statements after an if are printed in each of its branches, so 24 ifs in a row give 2^24 copies of the rest.
		String ifs = IntStream.range(0, 24).mapToObj(i -> "if self.n > " + i + " then self.b := true end").collect(Collectors.joining(";\n    "));
		Path model = deepModel(cwd, "b : Boolean init: false", ifs, "self.n >= 0");
		List<String> flags = List.of("-Xmx256m");
		Map<String, Object> verdict = quietInternalError(cwd, model, flags, "tla out");
		assertEquals("java.lang.OutOfMemoryError: Java heap space", verdict.get("message"), verdict.toString());
		Run run = console(cwd, model, flags, "tla out");
		assertTrue(pluginLines(run.lines()).contains("tla: INTERNAL_ERROR core: java.lang.OutOfMemoryError: Java heap space"), run.transcript());
	}

	@Test
	void C3_aRuntimeExceptionWhileRunningTlcIsAnInternalErrorAndTheSpecIsDeleted() throws IOException {
		Path cwd = Env.tempDir("c3");
		Path model = deepModel(cwd, "self.n >= 0");
		List<String> flags = List.of("-Djava.io.tmpdir=" + cwd.resolve("no-such-folder"));
		String command = "tla -check -tlc " + Env.tlcJar() + " out";
		Map<String, Object> verdict = quietInternalError(cwd, model, flags, command);
		assertTrue(String.valueOf(verdict.get("message")).startsWith("java.io.UncheckedIOException: java.nio.file.NoSuchFileException: "),
				verdict.toString());
		assertTrue(verdict.get("slice") instanceof List<?> slice && slice.size() == 4
				&& slice.stream().allMatch(e -> e instanceof Map<?, ?> element && "translated".equals(element.get("status"))),
				"the four elements of the slice are translated: " + verdict);
		Run run = console(cwd, model, flags, command);
		List<String> lines = pluginLines(run.lines());
		int error = 0;
		while (error < lines.size()
				&& !lines.get(error).startsWith("tla: INTERNAL_ERROR tlc: java.io.UncheckedIOException: java.nio.file.NoSuchFileException: ")) {
			error++;
		}
		assertTrue(error < lines.size(), run.transcript());
		assertEquals(List.of("tla: deleted out/Deep.cfg", "tla: deleted out/Deep.tla"), lines.subList(error + 1, lines.size()), run.transcript());
	}

	@Test
	void C4_aRunThatThrowsNothingKeepsItsSpecAndHasNoMessage() throws IOException {
		Path cwd = Env.tempDir("c4");
		Path model = deepModel(cwd, "self.n + 0 + 0 + 0 >= 0");
		Run quiet = UseShell.run(cwd, Optional.of(model), true, "tla out");
		assertEquals(0, quiet.exit(), quiet.transcript());
		assertEquals(List.of("Deep.cfg", "Deep.tla", "tla-verdict.json"), UseShell.outFiles(cwd));
		Map<String, Object> verdict = verdict(cwd.resolve("out"));
		assertEquals("generated", verdict.get("outcome"), verdict.toString());
		assertFalse(verdict.containsKey("message"), verdict.toString());
	}

	@Test
	void C5_aPluginErrorKeepsItsConsoleLineAndGetsAMessage() throws IOException {
		assertEquals(0, Log.quietExitStatus(true), "no error may be flagged before the run");
		Path out = Env.tempDir("c5");
		List<String> lines = runWithModelThatThrows(() -> new PluginError("probe"), out);
		assertEquals(List.of("tla: INTERNAL_ERROR plugin: probe"), lines);
		assertEquals(2, Log.quietExitStatus(true));
		Map<String, Object> verdict = verdict(out);
		assertInternalError(verdict);
		assertEquals("org.tzi.use.tla.api.PluginError: probe", verdict.get("message"), verdict.toString());
	}

	@Test
	void C6_aRuntimeExceptionInTheReadStageIsAnInternalError() throws IOException {
		Path out = Env.tempDir("c6");
		List<String> lines = runWithModelThatThrows(() -> new IllegalStateException("probe"), out);
		assertEquals(List.of("tla: INTERNAL_ERROR read: java.lang.IllegalStateException: probe"), lines);
		Map<String, Object> verdict = verdict(out);
		assertInternalError(verdict);
		assertEquals("java.lang.IllegalStateException: probe", verdict.get("message"), verdict.toString());
	}

	/** Runs {@code tla <out>} on a model whose read throws, and returns the plugin's console lines. */
	private static List<String> runWithModelThatThrows(Supplier<RuntimeException> thrown, Path out) {
		Session session = new Session();
		session.setSystem(new MSystem(new ThrowingModel(thrown)));
		CONSOLE.reset();
		assertDoesNotThrow(() -> new TlaCommand().performCommand(new Command(session, out.toString())));
		return pluginLines(CONSOLE.toString(StandardCharsets.UTF_8).lines().toList());
	}

	/** A model whose name can be read and whose annotations, the next thing the read stage asks for, throw. */
	private static final class ThrowingModel extends MModel {
		private final Supplier<RuntimeException> thrown;

		ThrowingModel(Supplier<RuntimeException> thrown) {
			super("Deep");
			this.thrown = thrown;
		}

		// The supplier creates the throwable here, so that its stack trace passes through the read stage.
		@Override
		public Map<String, MElementAnnotation> getAllAnnotations() {
			throw thrown.get();
		}
	}

	private record Command(Session session, String outDir) implements IPluginShellCmd {
		@Override
		public Session getSession() {
			return session;
		}

		@Override
		public String[] getCmdArgumentList() {
			return new String[] { outDir };
		}

		@Override
		public String getCmdArguments() {
			return outDir;
		}

		@Override
		public String getCmd() {
			return "tla";
		}

		@Override
		public Shell getShell() {
			throw new UnsupportedOperationException();
		}

		@Override
		public void executeCmd(String cmd, String cmdArguments, String[] argList) {
			throw new UnsupportedOperationException();
		}
	}
}
