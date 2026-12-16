package org.tzi.use.tlachecks;

import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Runs the ci.sh of the skill folder .claude/skills/&lt;skill&gt; that the system property "skill" names,
 * on the shipped distribution. The build has one target per folder verify-tla-plugin*, so a change to one
 * skill reruns that skill only, and a new skill gets its target from the build generator. The build passes
 * each input as a system property, and every ci.sh takes the same four arguments: the USE home, the plugin
 * jar, tla2tools.jar and an empty work folder. Each ci.sh writes its output to a log next to that folder.
 */
class TlaPluginSkillsIT {
	private static final Path REPO = Path.of(System.getProperty("repo")).toAbsolutePath().normalize();
	private static final Path SKILLS = REPO.resolve(".claude/skills");
	private static final String USE_HOME = System.getProperty("use.home");
	private static final String PLUGIN_JAR = System.getProperty("shipped.jar");
	private static final String TLA2TOOLS = System.getProperty("tla2tools");
	private static final Path WORK = Path.of(System.getProperty("work"));
	private static final String SKILL = System.getProperty("skill", "");

	@TestFactory
	Stream<DynamicTest> skills() {
		if (!SKILL.startsWith("verify-tla-plugin") || !Files.isDirectory(SKILLS.resolve(SKILL))) {
			return Stream.of(dynamicTest("skills", () -> fail("no verify-tla-plugin* skill folder named by the "
					+ "system property skill, \"" + SKILL + "\", under " + SKILLS)));
		}
		return Stream.of(dynamicTest(SKILL, () -> skill(SKILLS.resolve(SKILL))));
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
