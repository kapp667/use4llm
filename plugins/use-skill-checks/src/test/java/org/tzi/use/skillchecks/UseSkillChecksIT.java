package org.tzi.use.skillchecks;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Every verification skill check of USE: one test per verify-use journey through drive.sh, the
 * control of prove.sh, and one test per Python check. The POM passes each input as a system
 * property. Each script writes its output to a log under the evidence folder.
 */
class UseSkillChecksIT {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final Path USE_HOME = Path.of(System.getProperty("use.home"));
	private static final Path USE_JAR = Path.of(System.getProperty("use.jar"));
	private static final Path EVIDENCE = Path.of(System.getProperty("evidence"));
	private static final Path SKILLS = REPO.resolve(".claude/skills");
	private static final Path JOURNEYS = SKILLS.resolve("verify-use/journeys");

	/** The Python checks of the USE skills, each with its default scope. */
	private static final List<String> CHECKS = List.of(
			"verify-label-transparency/label_transparency.py",
			"verify-shell-pause/shell_pause_check.py",
			"verify-printed-expression/printed_expression_check.py",
			"verify-assert-transparency/assert_transparency.py",
			"verify-powerset/powerset_check.py",
			"verify-map/map_check.py",
			"verify-constants/constants_check.py",
			"verify-goto/goto_check.py",
			"verify-await/await_check.py",
			"verify-process/process_check.py",
			"verify-exit-status/exit_status_check.py",
			"verify-failed-call/failed_call_check.py",
			"verify-imports/imports_check.py",
			"verify-annotations/annotations_check.py");

	@TestFactory
	Stream<DynamicTest> journeys() throws IOException {
		List<Path> journeys;
		try (Stream<Path> folders = Files.list(JOURNEYS)) {
			journeys = folders.filter(Files::isDirectory).sorted().collect(Collectors.toList());
		}
		if (journeys.isEmpty()) {
			return Stream.of(dynamicTest("journeys", () -> fail("no journey under " + JOURNEYS)));
		}
		return journeys.stream().map(j -> dynamicTest(j.getFileName().toString(),
				() -> drive(j, EVIDENCE.resolve("journeys").resolve(j.getFileName()))));
	}

	/** The control of prove.sh: the label journey with "-> 7" changed to "-> 8" must fail. */
	@Test
	void driveFailsOnAWrongValue() throws Exception {
		Path control = EVIDENCE.resolve("control/journey");
		delete(control);
		Files.createDirectories(control);
		try (Stream<Path> files = Files.list(JOURNEYS.resolve("label"))) {
			for (Path f : (Iterable<Path>) files::iterator) {
				Files.copy(f, control.resolve(f.getFileName()));
			}
		}
		Path expected = control.resolve("expected.txt");
		String right = Files.readString(expected);
		String wrong = right.replaceFirst("(?m)^-> 7 : Integer$", "-> 8 : Integer");
		assertNotEquals(right, wrong, "the label journey has no line '-> 7 : Integer' to change");
		Files.writeString(expected, wrong);
		try {
			drive(control, EVIDENCE.resolve("control/evidence"));
		} catch (AssertionError failedAsRequired) {
			return;
		}
		fail("drive.sh passed the label journey with a wrong value, so it does not compare values");
	}

	@TestFactory
	Stream<DynamicTest> pythonChecks() {
		return CHECKS.stream().map(check -> {
			String skill = check.substring(0, check.indexOf('/'));
			return dynamicTest(skill, () -> Script.cases(Script.check(
					List.of("python3", "-I", SKILLS.resolve(check).toString(), "check",
							"--jar", USE_JAR.toString(), "--use-home", USE_HOME.toString()),
					REPO, Map.of(), EVIDENCE.resolve(skill + ".log"))));
		});
	}

	/** drive.sh refuses a missing jar but runs USE on any USE_HOME, so the home is checked here. */
	private static void drive(Path journey, Path evidence) throws Exception {
		Script.input(USE_HOME.resolve("etc/use.properties"));
		delete(evidence);
		Script.check(List.of("bash", SKILLS.resolve("verify-use/scripts/drive.sh").toString(),
				journey.toString(), evidence.toString()),
				REPO, Map.of("USE_HOME", USE_HOME.toString()), Path.of(evidence + ".log"));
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
