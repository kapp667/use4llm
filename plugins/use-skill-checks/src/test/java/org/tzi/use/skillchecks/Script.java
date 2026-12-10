package org.tzi.use.skillchecks;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs one check script and reports its exit status through JUnit. Maven turns every non-zero
 * status into exit 1, so the Failsafe report is where a broken check differs from a check that
 * could not run. Exit 1 is a failure. Any other non-zero status, such as exit 2 for a missing
 * input, is an error.
 */
final class Script {
	private static final Pattern PASS = Pattern.compile("^PASS (\\d+) ", Pattern.MULTILINE);

	private Script() {
	}

	/**
	 * Runs the command in dir with env added to its environment, writes its output to log and
	 * returns that output on exit 0. Exit 1 fails with the output. Any other non-zero status throws
	 * IllegalStateException with the output.
	 */
	static String check(List<String> command, Path dir, Map<String, String> env, Path log)
			throws IOException, InterruptedException {
		Files.createDirectories(log.getParent());
		ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile())
				.redirectErrorStream(true).redirectOutput(log.toFile());
		builder.environment().putAll(env);
		Process process = builder.start();
		process.getOutputStream().close();
		int status = process.waitFor();
		String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
		if (status == 1) {
			fail(command + " exited 1:\n" + output);
		}
		if (status != 0) {
			throw new IllegalStateException(command + " could not run, exit " + status + ":\n" + output);
		}
		return output;
	}

	/** The case count of the last PASS line. Fails when no PASS line gives a count, or the count is zero. */
	static int cases(String output) {
		Matcher pass = PASS.matcher(output);
		String count = null;
		while (pass.find()) {
			count = pass.group(1);
		}
		if (count == null) {
			fail("no PASS line with a case count:\n" + output);
		}
		int cases = Integer.parseInt(count);
		if (cases == 0) {
			fail("verified zero cases:\n" + output);
		}
		return cases;
	}

	/** The path. Throws IllegalStateException when it does not exist. */
	static Path input(Path path) {
		if (!Files.exists(path)) {
			throw new IllegalStateException("missing input: " + path);
		}
		return path;
	}
}
