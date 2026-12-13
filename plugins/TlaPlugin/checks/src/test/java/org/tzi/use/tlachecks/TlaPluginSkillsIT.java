package org.tzi.use.tlachecks;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * One test per folder .claude/skills/verify-tla-plugin*: runs its ci.sh on the shipped
 * distribution, so a new skill runs with no list to update. The POM passes each input as a system
 * property, and every ci.sh takes the same four arguments: the USE home, the plugin jar,
 * tla2tools.jar and an empty work folder. Each ci.sh writes its output to a log next to that folder.
 * The system property "skip" lists skill folders, separated by commas, that the build runs as targets of
 * their own, so this test leaves them out.
 */
class TlaPluginSkillsIT {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final Path SKILLS = REPO.resolve(".claude/skills");
	private static final String USE_HOME = System.getProperty("use.home");
	private static final String PLUGIN_JAR = System.getProperty("shipped.jar");
	private static final String TLA2TOOLS = System.getProperty("tla2tools");
	private static final Path WORK = Path.of(System.getProperty("work"));
	private static final Set<String> SKIP = Set.copyOf(List.of(System.getProperty("skip", "").split(",")));

	@TestFactory
	Stream<DynamicTest> skills() throws IOException {
		List<Path> skills;
		try (Stream<Path> folders = Files.list(SKILLS)) {
			skills = folders.filter(f -> Files.isDirectory(f)
					&& f.getFileName().toString().startsWith("verify-tla-plugin")
					&& !SKIP.contains(f.getFileName().toString())).sorted()
					.collect(Collectors.toList());
		}
		if (skills.isEmpty()) {
			return Stream.of(dynamicTest("skills", () -> fail("no verify-tla-plugin* skill under " + SKILLS)));
		}
		return skills.stream().map(s -> dynamicTest(s.getFileName().toString(), () -> skill(s)));
	}

	private static void skill(Path skill) throws Exception {
		Path ci = skill.resolve("ci.sh");
		if (!Files.isExecutable(ci)) {
			fail("no executable ci.sh in " + skill);
		}
		Path work = WORK.resolve(skill.getFileName());
		delete(work);
		Files.createDirectories(work);
		Script.check(List.of(ci.toString(), USE_HOME, PLUGIN_JAR, TLA2TOOLS, work.toString()), REPO,
				Path.of(work + ".log"));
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
