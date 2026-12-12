package org.tzi.use.mvoracle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * The ModelValidator oracle of ci/oracle on its two corpora, one test each. run.sh solves every
 * model of the corpus with the distribution's ModelValidatorPlugin.jar and judges each solution with
 * USE's check. compare.sh then compares the verdicts with ci/oracle/expected/<corpus>.tsv. Both
 * scripts run, so a failed test reports both outcomes.
 */
class OracleIT {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final Path USE = Path.of(System.getProperty("use"));
	private static final Path USE_TESTS = Path.of(System.getProperty("use.tests"));
	private static final Path EVIDENCE = Path.of(System.getProperty("evidence"));

	/** The examples folder of the distribution. */
	@Test
	void examples() throws Exception {
		Path home = useHome();
		corpus("examples", home.resolve("examples"), home.resolve("lib/plugins"));
	}

	/** USE's own test models at v7.5.0, with the plugin jars of the distribution. */
	@Test
	void tests() throws Exception {
		corpus("tests", USE_TESTS, useHome().resolve("lib/plugins"));
	}

	private static void corpus(String name, Path models, Path plugins) throws Exception {
		Path out = EVIDENCE.resolve("oracle").resolve(name);
		// run.sh reuses the private USE copy of an earlier run, which holds an older plugin jar.
		delete(out);
		AssertionError broken = null;
		try {
			String output = Script.check(List.of("bash", REPO.resolve("ci/oracle/run.sh").toString(),
					USE.toString(), plugins.toString(), models.toString(), out.toString()),
					REPO, Map.of(), Path.of(out + ".log"));
			Script.count(output, "oracle:");
		} catch (AssertionError e) {
			broken = e;
		}
		try {
			Script.check(List.of("bash", REPO.resolve("ci/oracle/compare.sh").toString(),
					REPO.resolve("ci/oracle/expected/" + name + ".tsv").toString(),
					out.resolve("oracle.tsv").toString()), REPO, Map.of(), Path.of(out + ".compare.log"));
		} catch (AssertionError e) {
			if (broken == null) {
				throw e;
			}
			broken.addSuppressed(e);
		}
		if (broken != null) {
			throw broken;
		}
	}

	/** The folder above lib/use-gui.jar. The zip may or may not have a top folder. */
	private static Path useHome() throws IOException {
		try (Stream<Path> paths = Files.walk(USE, 3)) {
			return paths.filter(p -> p.endsWith("lib/use-gui.jar")).sorted().findFirst()
					.map(p -> p.getParent().getParent())
					.orElseThrow(() -> new IllegalStateException("missing input: lib/use-gui.jar under " + USE));
		}
	}

	private static void delete(Path folder) throws IOException {
		if (!Files.exists(folder)) {
			return;
		}
		try (Stream<Path> paths = Files.walk(folder)) {
			for (Path p : (Iterable<Path>) paths.sorted(Comparator.reverseOrder())::iterator) {
				Files.delete(p);
			}
		}
	}
}
