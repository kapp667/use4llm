package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;
import org.tzi.use.tla.support.UseShell.Run;

/**
 * Claims T1 and T3 of spec 15: {@code tla -check -timeout N} ends a check that has no end, with the status 5 and a
 * verdict file, and a bound that is not an integer of at least 1 is a usage error. The judge is the wall clock and the
 * process table.
 */
class TimeoutShellTest {
	private static final String USAGE = "usage: tla [-check] [-tlc <jar>] [-timeout <seconds>] <outDir>";

	private static Path model(String name) throws IOException {
		Path cwd = Env.tempDir("timeout-" + name);
		return Files.writeString(cwd.resolve(name + ".use"), Env.resource("verdict/" + name + ".use"));
	}

	private static long count(Path cwd) throws IOException {
		Path out = cwd.resolve("out");
		if (!Files.isDirectory(out)) {
			return 0;
		}
		try (Stream<Path> files = Files.list(out)) {
			return files.filter(p -> p.toString().endsWith(".tla") || p.toString().endsWith(".cfg")).count();
		}
	}

	@Test
	void T1_aCheckWithNoEndExitsFiveWithinTenSecondsAndLeavesNoSpecAndNoTlcProcess() throws IOException {
		Path model = model("unbounded");
		Path cwd = model.getParent();
		long start = System.nanoTime();
		int exit = UseShell.exitCode(cwd, model, "tla -check -timeout 5 -tlc " + Env.tlcJar() + " out");
		Duration took = Duration.ofNanos(System.nanoTime() - start);
		assertEquals(5, exit);
		assertTrue(took.toSeconds() < 10, "the run ends within 10 s, it took " + took.toMillis() + " ms");
		Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
		assertEquals("timeout", verdict.get("outcome"));
		assertEquals(5L, verdict.get("exit_status"));
		@SuppressWarnings("unchecked")
		List<Map<String, Object>> refusals = (List<Map<String, Object>>) verdict.get("refusals");
		assertEquals(1, refusals.size(), refusals.toString());
		assertEquals("TLC_TIMEOUT", refusals.get(0).get("code"));
		assertEquals("TLC ran past 5 seconds", refusals.get(0).get("message"));
		assertEquals(0, count(cwd), "no .tla and no .cfg is left");
		String tmp = System.getProperty("java.io.tmpdir");
		List<String> left = ProcessHandle.allProcesses().map(p -> p.info().commandLine().orElse(""))
				.filter(c -> c.contains("tlc2.TLC") && c.contains(tmp)).toList();
		assertEquals(List.of(), left, "TLC processes of the run");
	}

	@ParameterizedTest
	@ValueSource(strings = { "-timeout 0", "-timeout -1", "-timeout x", "-timeout" })
	void T3_aBoundThatIsNotAnIntegerOfAtLeastOneIsAUsageErrorWithExitFour(String option) throws IOException {
		Path model = model("fire");
		Path cwd = model.getParent();
		String command = "tla -check " + option + " -tlc " + Env.tlcJar() + " out";
		Run loud = UseShell.run(cwd, Optional.of(model), false, command);
		assertEquals(1, loud.matching("tla: TLA_USAGE -: " + USAGE).size(), loud.transcript());
		assertEquals(4, UseShell.exitCode(model.getParent(), model, command));
		assertEquals(0, count(cwd), "a usage error writes no spec");
	}

	@Test
	void T3_aValidBoundDoesNotChangeAPassingRun() throws IOException {
		Path model = model("fire");
		assertEquals(0, UseShell.exitCode(model.getParent(), model, "tla -check -timeout 60 -tlc " + Env.tlcJar() + " out"));
	}
}
