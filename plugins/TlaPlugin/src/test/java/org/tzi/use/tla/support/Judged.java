package org.tzi.use.tla.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One USE run that builds a state, runs USE's own check on it, then runs {@code tla -check} on the same model, so that the
 * plugin's verdict is judged against USE's. Also reads the check and violation lines of any transcript.
 */
public record Judged(UseShell.Run run, Path cwd) {
	private static final Pattern USE_VERDICT = Pattern.compile("checking invariant \\(\\d+\\) `\\w+::(\\w+)': (.*)");
	private static final Pattern VIOLATED = Pattern.compile("Error: tla: INVARIANT_VIOLATED (\\w+) after (\\d+) steps");

	/** The invariants that USE's check rejects, at the last check of the transcript. */
	public static List<String> rejected(UseShell.Run run) {
		Map<String, String> verdicts = new LinkedHashMap<>();
		String pending = null;
		for (String line : run.lines()) {
			Matcher m = USE_VERDICT.matcher(line);
			if (m.matches()) {
				pending = m.group(1);
				if (!m.group(2).isEmpty()) {
					verdicts.put(pending, m.group(2));
				}
			} else if (line.equals("N/A") && pending != null) {
				// A refused query prints its warning first, and N/A on a later line.
				verdicts.put(pending, line);
			}
		}
		assertFalse(verdicts.isEmpty(), "USE checked no invariant:\n" + run.transcript());
		return verdicts.entrySet().stream().filter(e -> !e.getValue().equals("OK.")).map(Map.Entry::getKey).toList();
	}

	/** The invariants that {@code tla -check} reports violated. */
	public static List<String> violated(UseShell.Run run) {
		return run.matching("Error:").stream().map(VIOLATED::matcher).filter(Matcher::matches).map(m -> m.group(1)).toList();
	}

	/** Runs the state commands (they end in {@code check}), then {@code tla -check} into {@code out}. */
	public static Judged of(String model, String... state) {
		try {
			Path file = Env.tempDir("judged-model").resolve("m.use");
			Files.writeString(file, model);
			Path cwd = Env.tempDir("judged");
			List<String> commands = new ArrayList<>(List.of(state));
			commands.add("tla -check -tlc " + Env.tlcJar() + " out");
			return new Judged(UseShell.run(cwd, Optional.of(file), false, commands.toArray(String[]::new)), cwd);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	public List<String> errors() {
		return run.matching("Error: tla:");
	}

	private String verdictFile() {
		try {
			return Files.readString(cwd.resolve("out/tla-verdict.json"));
		} catch (IOException e) {
			throw new AssertionError("no verdict file:\n" + run.transcript(), e);
		}
	}

	private void assertExitStatus(int status) {
		assertTrue(verdictFile().contains("\"exit_status\":" + status + ","), run.transcript() + "\n" + verdictFile());
	}

	/** USE rejects {@code Lt}, and the plugin reports it violated after {@code steps} steps. */
	public void assertViolatedAsInUse(int steps) {
		assertEquals(List.of("Lt"), rejected(run), "USE's check\n" + run.transcript());
		assertEquals(List.of("Error: tla: INVARIANT_VIOLATED Lt after " + steps + " steps"), errors(), run.transcript());
		assertExitStatus(12);
	}

	/** USE's check passes, and the run prints no error and passes. */
	public void assertPassAsInUse() {
		assertEquals(List.of(), rejected(run), "USE's check\n" + run.transcript());
		assertEquals(List.of(), run.matching("Error:"), run.transcript());
		assertTrue(verdictFile().contains("\"outcome\":\"pass\""), run.transcript() + "\n" + verdictFile());
		assertExitStatus(0);
	}

	/** USE's check does not accept {@code Lt}, and the run stops with exactly this line and this exit status. */
	public void assertStopsWhereUseRejects(String line, int status) {
		assertEquals(List.of("Lt"), rejected(run), "USE's check\n" + run.transcript());
		assertStops(line, status);
	}

	/** The run stops with exactly this line and this exit status. */
	public void assertStops(String line, int status) {
		assertEquals(List.of(line), errors(), run.transcript());
		assertExitStatus(status);
	}
}
