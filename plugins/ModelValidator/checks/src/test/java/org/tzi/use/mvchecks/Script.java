package org.tzi.use.mvchecks;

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

	/** The count of the first line that starts with label. Fails when no line gives one, or it is zero. */
	static int count(String output, String label) {
		Matcher m = Pattern.compile("(?m)^" + Pattern.quote(label) + " (\\d+)").matcher(output);
		if (!m.find()) {
			fail("no line '" + label + " <n>':\n" + output);
		}
		int n = Integer.parseInt(m.group(1));
		if (n == 0) {
			fail("verified zero cases, " + label + " 0:\n" + output);
		}
		return n;
	}
}
