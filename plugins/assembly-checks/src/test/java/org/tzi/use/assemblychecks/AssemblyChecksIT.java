package org.tzi.use.assemblychecks;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The checks of the USE binary zip, one test per script. Maven turns every non-zero status into
 * exit 1, so the Failsafe report is where a broken zip differs from a missing input. Exit 1 is a
 * failure. Any other non-zero status, such as exit 2 for a missing zip or jar, is an error.
 */
class AssemblyChecksIT {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final String ZIP = Path.of(System.getProperty("zip")).toAbsolutePath().normalize().toString();

	@Test
	void zipShipsTheForkPlugins() throws Exception {
		run("use-assembly/check-plugins.sh");
	}

	@Test
	void zipShipsTheJarsThisReactorBuilt() throws Exception {
		run("ci/check-jar-source.sh");
	}

	private static void run(String script) throws IOException, InterruptedException {
		List<String> command = List.of("bash", REPO.resolve(script).toString(), ZIP);
		Process process = new ProcessBuilder(command).directory(REPO.toFile()).redirectErrorStream(true).start();
		process.getOutputStream().close();
		String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		int status = process.waitFor();
		System.out.print(output);
		if (status == 1) {
			fail(command + " exited 1:\n" + output);
		}
		if (status != 0) {
			throw new IllegalStateException(command + " could not run, exit " + status + ":\n" + output);
		}
	}
}
