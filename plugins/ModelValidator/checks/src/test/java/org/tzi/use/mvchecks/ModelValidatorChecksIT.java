package org.tzi.use.mvchecks;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The ModelValidator's checks: the translation oracle of ci/translation-oracle, and one test per
 * end-to-end journey of ci/journeys through the drive.sh and judge.sh of verify-modelvalidator. The
 * POM passes each input as a system property. Each script writes its output to a log under the
 * evidence folder.
 */
class ModelValidatorChecksIT {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final Path USE = Path.of(System.getProperty("use"));
	private static final Path MV_JAR = Path.of(System.getProperty("mv.jar"));
	private static final Path JUNIT = Path.of(System.getProperty("junit"));
	private static final Path EVIDENCE = Path.of(System.getProperty("evidence"));
	private static final Path SCRIPTS = REPO.resolve(".claude/skills/verify-modelvalidator/scripts");
	private static final Path JOURNEYS = REPO.resolve("ci/journeys");
	private static final Path WORK = EVIDENCE.resolve("journeys/work");

	private static boolean setUp;

	/** The one corpus, ci/translation-oracle. It must compare at least one expression in one state. */
	@Test
	void translationOracle() throws Exception {
		Path out = EVIDENCE.resolve("translation-oracle");
		String output = Script.check(List.of("bash", REPO.resolve("ci/translation-oracle/run.sh").toString(),
				USE.toString(), MV_JAR.toString(), JUNIT.toString(), out.toString()),
				REPO, Map.of(), Path.of(out + ".log"));
		Script.count(output, "expressions:");
		Script.count(output, "states:");
	}

	/** Each folder of ci/journeys with a judge.args. A folder with a run.sh is a USE journey. */
	@TestFactory
	Stream<DynamicTest> journeys() throws IOException {
		List<Path> journeys;
		try (Stream<Path> folders = Files.list(JOURNEYS)) {
			journeys = folders.filter(f -> Files.isDirectory(f) && !Files.exists(f.resolve("run.sh")))
					.sorted().collect(Collectors.toList());
		}
		if (journeys.isEmpty()) {
			return Stream.of(dynamicTest("journeys", () -> fail("no journey under " + JOURNEYS)));
		}
		return journeys.stream().map(j -> dynamicTest(j.getFileName().toString(), () -> journey(j)));
	}

	private static void journey(Path journey) throws Exception {
		setUp();
		Path evidence = EVIDENCE.resolve("journeys/e2e").resolve(journey.getFileName());
		delete(evidence);
		Script.check(List.of("bash", SCRIPTS.resolve("drive.sh").toString(), WORK.toString(),
				journey.resolve("model.use").toString(), journey.resolve("journey.cmd").toString(),
				evidence.toString()), REPO, Map.of(), Path.of(evidence + ".drive.log"));
		// judge.args is quoted as xargs reads it, so xargs splits it into the judge's arguments.
		String words = Script.check(List.of("xargs", "-r", "-a", journey.resolve("judge.args").toString(),
				"printf", "%s\\0"), REPO, Map.of(), Path.of(evidence + ".args"));
		List<String> judge = new ArrayList<>(List.of("bash", SCRIPTS.resolve("judge.sh").toString(),
				evidence.toString()));
		if (!words.isEmpty()) {
			judge.addAll(List.of(words.substring(0, words.length() - 1).split("\0", -1)));
		}
		Script.check(judge, REPO, Map.of(), Path.of(evidence + ".judge.log"));
	}

	/** Makes the private USE that loads the ModelValidator jar, once for all journeys. */
	private static synchronized void setUp() throws Exception {
		if (!setUp) {
			Script.check(List.of("bash", SCRIPTS.resolve("setup.sh").toString(), USE.toString(),
					MV_JAR.toString(), WORK.toString()), REPO, Map.of(), Path.of(WORK + ".log"));
			setUp = true;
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
