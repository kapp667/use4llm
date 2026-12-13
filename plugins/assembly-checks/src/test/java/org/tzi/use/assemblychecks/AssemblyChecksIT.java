package org.tzi.use.assemblychecks;

import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;

/**
 * The checks of the USE binary zip, one test per check. Maven turns every non-zero status into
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

	/**
	 * Each plugin jar of the zip is byte for byte the jar that the build made for it. The system property
	 * {@code plugin.jars} lists the jars as {@code <name in lib/plugins>=<path of the built jar>}, separated by
	 * a space, one pair for ModelValidatorPlugin.jar and one for TlaPlugin.jar.
	 */
	@Test
	void zipShipsTheJarsThisReactorBuilt() throws Exception {
		List<String> pairs = Arrays.stream(System.getProperty("plugin.jars", "").trim().split("\\s+"))
				.filter(p -> !p.isEmpty()).toList();
		if (pairs.size() != 2) {
			throw new IllegalStateException("missing input: plugin.jars names " + pairs.size() + " jars, not 2");
		}
		try (ZipFile zip = new ZipFile(ZIP)) {
			for (String pair : pairs) {
				String name = pair.substring(0, pair.indexOf('='));
				Path built = Path.of(pair.substring(pair.indexOf('=') + 1));
				ZipEntry entry = zip.getEntry("use-7.5.0/lib/plugins/" + name);
				if (entry == null) {
					fail("lib/plugins/" + name + " is missing from " + ZIP);
				}
				try (InputStream in = zip.getInputStream(entry)) {
					if (!Arrays.equals(in.readAllBytes(), Files.readAllBytes(built))) {
						fail("lib/plugins/" + name + " differs from the jar the build made: " + built);
					}
				}
			}
		}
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
