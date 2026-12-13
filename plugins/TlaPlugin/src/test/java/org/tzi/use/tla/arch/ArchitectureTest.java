package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Outcome;

/** The rules R1 to R6 over the plugin's main classes, found through the location of an api class, a class folder or a jar. */
class ArchitectureTest {
	private static JavaClasses mainClasses() throws IOException, URISyntaxException {
		Path root = Path.of(Outcome.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		if (Files.isDirectory(root)) {
			return new ClassFileImporter().importPath(root);
		}
		try (JarFile jar = new JarFile(root.toFile())) {
			return new ClassFileImporter().importJar(jar);
		}
	}

	@Test
	void theMainClassesFollowEveryRule() throws Exception {
		JavaClasses classes = mainClasses();
		assertTrue(classes.stream().anyMatch(c -> c.getPackageName().equals("org.tzi.use.tla.shell")), "the shell is in the import");
		assertTrue(classes.stream().anyMatch(c -> c.getPackageName().equals("org.tzi.use.tla.api")), "api is in the import");
		assertTrue(classes.stream().noneMatch(c -> c.getPackageName().startsWith("org.tzi.use.tla.arch")), "no test class in the import");
		List<ComponentRow> rows = ComponentTable.load();
		assertEquals(List.of(), ClosingRules.violations(ArchitectureRules.all(rows), classes));
	}

	@Test
	void P29_allCarriesOneR2RulePerRowOfTheTable() {
		List<ComponentRow> rows = ComponentTable.load();
		var r2 = ArchitectureRules.all(rows).keySet().stream().filter(k -> k.startsWith("R2 ")).toList();
		assertEquals(rows.stream().map(r -> "R2 " + r.name()).toList(), r2);
	}

	@Test
	void everyRowOfTheTableNamesAnExistingPackageOfTheMainClasses() throws Exception {
		JavaClasses classes = mainClasses();
		for (ComponentRow row : ComponentTable.load()) {
			assertTrue(classes.stream().anyMatch(c -> c.getPackageName().equals(row.pkg())), "no class in " + row.pkg());
		}
	}
}
