package org.tzi.use.tlachecks;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
	 * Runs the command in dir and writes its output to log. Exit 1 fails with the output. Any other
	 * non-zero status throws IllegalStateException with the output.
	 */
	static void check(List<String> command, Path dir, Path log) throws IOException, InterruptedException {
		Files.createDirectories(log.getParent());
		Process process = new ProcessBuilder(command).directory(dir.toFile())
				.redirectErrorStream(true).redirectOutput(log.toFile()).start();
		process.getOutputStream().close();
		int status = process.waitFor();
		String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
		if (status == 1) {
			fail(command + " exited 1:\n" + output);
		}
		if (status != 0) {
			throw new IllegalStateException(command + " could not run, exit " + status + ":\n" + output);
		}
	}
}
