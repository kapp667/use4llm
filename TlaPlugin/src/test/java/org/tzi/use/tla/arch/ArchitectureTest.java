package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Outcome;

/** The rules R1 to R6 over the plugin's main classes, found through the location of an api class. */
class ArchitectureTest {
	private static JavaClasses mainClasses() throws IOException, URISyntaxException {
		Path root = Path.of(Outcome.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		return new ClassFileImporter().importPath(root);
	}

	@Test
	void theMainClassesFollowEveryRule() throws Exception {
		JavaClasses classes = mainClasses();
		assertTrue(classes.stream().anyMatch(c -> c.getPackageName().equals("org.tzi.use.tla.shell")), "the shell is in the import");
		assertTrue(classes.stream().anyMatch(c -> c.getPackageName().equals("org.tzi.use.tla.api")), "api is in the import");
		assertTrue(classes.stream().noneMatch(c -> c.getPackageName().startsWith("org.tzi.use.tla.arch")), "no test class in the import");
		List<ComponentRow> rows = ComponentTable.load();
		for (var rule : ArchitectureRules.all(rows).entrySet()) {
			rule.getValue().check(classes);
		}
		for (ComponentRow row : rows) {
			ArchitectureRules.onlyAllowed(row).check(classes);
		}
	}

	@Test
	void everyRowOfTheTableNamesAnExistingPackageOfTheMainClasses() throws Exception {
		JavaClasses classes = mainClasses();
		for (ComponentRow row : ComponentTable.load()) {
			assertTrue(classes.stream().anyMatch(c -> c.getPackageName().equals(row.pkg())), "no class in " + row.pkg());
		}
		assertEquals(6, ComponentTable.load().size());
	}
}
