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
import java.util.stream.Stream;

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

	/** The line that refuses an element whose name the generated spec cannot use. */
	public static String nameReserved(String element, String name) {
		return "Error: tla: NAME_RESERVED " + element + ": " + element + " has the reserved name " + name + " is not supported.";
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

	/** USE's check rejects exactly these invariants. */
	public Judged assertRejects(String... invariants) {
		assertEquals(sorted(List.of(invariants)), sorted(rejected(run)), "USE's check\n" + run.transcript());
		return this;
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

	/**
	 * The plugin removes exactly these elements from the slice for this cause, and the run does not pass. The order of the
	 * elements in the two lines is free.
	 */
	public void assertNotCovered(String cause, String... elements) {
		assertEquals(sorted(Stream.of(elements).map(e -> e + "(" + cause + ")").toList()),
				listed("tla: slice removed=", " omitted=none"), run.transcript());
		assertEquals(sorted(List.of(elements)), listed("Error: tla: PARTIAL_PASS the run did not cover ", ""), run.transcript());
		assertEquals(1, errors().size(), run.transcript());
		assertExitStatus(3);
	}

	/** The comma-separated entries of the one line that starts and ends this way, sorted. */
	private List<String> listed(String start, String end) {
		List<String> lines = run.lines().stream().filter(l -> l.startsWith(start) && l.endsWith(end)).toList();
		assertEquals(1, lines.size(), () -> "one line " + start + "..." + end + "\n" + run.transcript());
		return sorted(List.of(lines.get(0).substring(start.length(), lines.get(0).length() - end.length()).split(",")));
	}

	private static List<String> sorted(List<String> list) {
		return list.stream().sorted().toList();
	}

	/** The run stops with exactly these error lines, in any order, and this exit status. */
	public void assertStopsWithEach(List<String> lines, int status) {
		assertEquals(sorted(lines), sorted(errors()), run.transcript());
		assertExitStatus(status);
	}

	/** The run stops with exactly this line and this exit status. */
	public void assertStops(String line, int status) {
		assertEquals(List.of(line), errors(), run.transcript());
		assertExitStatus(status);
	}
}
