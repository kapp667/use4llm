package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.ApiDeletes;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.core.CorePrints;
import org.tzi.use.tla.core.CoreReflects;
import org.tzi.use.tla.core.CoreWritesFile;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.read.ReadTestPort;
import org.tzi.use.tla.read.ReadWritesFile;
import org.tzi.use.tla.read.Valued;
import org.tzi.use.tla.shell.ShellDebugCommand;
import org.tzi.use.tla.shell.ShellLogs;
import org.tzi.use.tla.shell.ShellUsesPort;
import org.tzi.use.tla.shell.ShellUsesRaw;
import org.tzi.use.tla.store.FixturePort;
import org.tzi.use.tla.tlc.TlcThread;

/**
 * Claims P1 to P11, P14, P15, P21 to P24: the rules that close the routes around the self-model's checks, on the main
 * classes and on one planted fixture per route. A rule reads the generated tables, so no value of a table is copied here.
 */
class ClosingRulesTest {
	private static final List<ComponentRow> ROWS = ComponentTable.load();
	private static final String SHELL_CMD = "org.tzi.use.runtime.shell.IPluginShellCmdDelegate";

	private static JavaClasses mainClasses() throws IOException, URISyntaxException {
		Path root = Path.of(Outcome.class.getProtectionDomain().getCodeSource().getLocation().toURI());
		return new ClassFileImporter().importPath(root);
	}

	/** The violations of the rules whose key starts with a prefix, over the main classes. */
	private static List<String> onMain(String prefix) throws IOException, URISyntaxException {
		Map<String, ArchRule> rules = ClosingRules.all(ROWS).entrySet().stream().filter(e -> e.getKey().startsWith(prefix))
				.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
		assertFalse(rules.isEmpty(), "no rule with the prefix " + prefix);
		return ClosingRules.violations(rules, mainClasses());
	}

	private static List<String> closing(Class<?>... classes) {
		return ClosingRules.violations(ClosingRules.all(ROWS), new ClassFileImporter().importClasses(classes));
	}

	/** True when one violation line is of the rule and names every text. */
	private static boolean names(List<String> violations, String rule, String... texts) {
		return violations.stream().anyMatch(v -> v.startsWith("violation " + rule) && List.of(texts).stream().allMatch(v::contains));
	}

	@Test
	void P1_theMainClassesHoldR7aAndR7b() throws Exception {
		assertEquals(List.of(), onMain("R7"));
	}

	@Test
	void P2_aCoreClassThatWritesAFileBreaksR7a() {
		List<String> v = closing(CoreWritesFile.class);
		assertTrue(names(v, "R7a core", "CoreWritesFile", "java.nio.file.Files"), v.toString());
	}

	@Test
	void P3_aCoreClassThatReadsSystemOutBreaksR7b() {
		List<String> v = closing(CorePrints.class);
		assertTrue(names(v, "R7b core", "CorePrints", "java.lang.System.out"), v.toString());
	}

	@Test
	void P4_reflectionInTheCoreBreaksR7aAndR7b() {
		List<String> v = closing(CoreReflects.class);
		assertTrue(names(v, "R7b core", "CoreReflects", "java.lang.Class.forName"), v.toString());
		assertTrue(names(v, "R7a core", "CoreReflects", "java.lang.reflect.Method"), v.toString());
	}

	@Test
	void P5_aReadClassThatDeletesAFileBreaksR7a() {
		List<String> v = closing(ReadWritesFile.class);
		assertTrue(names(v, "R7a read", "ReadWritesFile", "java.nio.file.Files"), v.toString());
	}

	@Test
	void P6_aTlcClassThatStartsAThreadBreaksNoRule() {
		assertEquals(List.of(), closing(TlcThread.class));
	}

	@Test
	void P7_theMainClassesHoldR11() throws Exception {
		assertEquals(List.of(), onMain("R11"));
	}

	@Test
	void P8_aDestructiveFinalClassInApiBreaksR11AndR7a() {
		List<String> v = closing(ApiDeletes.class);
		assertTrue(names(v, "R11", "ApiDeletes"), v.toString());
		assertTrue(names(v, "R7a api", "java.nio.file.Files"), v.toString());
	}

	@Test
	void P9_theMainClassesHoldR8() throws Exception {
		Set<String> allowed = ClosingRules.allowedPublicClasses(ClosingRules.mainRoots());
		assertEquals(List.of(), ClosingRules.violations(Map.of("R8", ClosingRules.publicClassesAreAllowed(allowed)), mainClasses()));
	}

	@Test
	void P10_aPublicNestedClassThatNoSignatureNamesBreaksR8() {
		Set<String> allowed = ClosingRules.allowedPublicClasses(Set.of(FixturePort.class.getName()));
		List<String> v = ClosingRules.violations(Map.of("R8", ClosingRules.publicClassesAreAllowed(allowed)),
				new ClassFileImporter().importClasses(FixturePort.class, FixturePort.Raw.class));
		assertTrue(names(v, "R8", "FixturePort$Raw"), v.toString());
		assertFalse(v.stream().anyMatch(l -> l.contains("FixturePort>")), "the port itself is allowed: " + v);
	}

	@Test
	void P11_thePermittedSubclassesOfAPortsParameterTypeAreAllowed() {
		Set<String> allowed = ClosingRules.allowedPublicClasses(Set.of(ReadTestPort.class.getName()));
		assertTrue(allowed.contains(NoConstants.class.getName()), allowed.toString());
		assertTrue(allowed.contains(Valued.class.getName()), allowed.toString());
	}

	@Test
	void P14_theMainClassesHoldR10() throws Exception {
		assertEquals(List.of(), onMain("R10"));
	}

	@Test
	void P15_aSecondShellCommandBreaksR10AndR8() {
		List<String> v = closing(ShellDebugCommand.class);
		assertTrue(names(v, "R10 " + SHELL_CMD, "ShellDebugCommand"), v.toString());
		Set<String> allowed = ClosingRules.allowedPublicClasses(ClosingRules.mainRoots());
		List<String> r8 = ClosingRules.violations(Map.of("R8", ClosingRules.publicClassesAreAllowed(allowed)),
				new ClassFileImporter().importClasses(ShellDebugCommand.class));
		assertTrue(names(r8, "R8", "ShellDebugCommand"), r8.toString());
	}

	@Test
	void P21_aPortThatTheRowListsGivesNoR2Violation() {
		assertEquals(List.of(), ClosingRules.violations(ArchitectureRules.all(ROWS), new ClassFileImporter().importClasses(ShellUsesPort.class)));
	}

	@Test
	void P22_aNestedTypeOfAPortIsNotAllowedByTheRowOfThePort() {
		ComponentRow shell = ROWS.stream().filter(r -> r.name().equals("shell")).findFirst().orElseThrow();
		ComponentRow row = new ComponentRow(shell.name(), shell.pkg(), Set.of(FixturePort.class.getName()), shell.mayUse());
		JavaClasses imported = new ClassFileImporter().importClasses(ShellUsesRaw.class, FixturePort.class, FixturePort.Raw.class);
		List<String> v = ClosingRules.violations(Map.of("R2 shell", ArchitectureRules.onlyAllowed(row)), imported);
		assertTrue(names(v, "R2 shell", "ShellUsesRaw", "FixturePort$Raw"), v.toString());
	}

	@Test
	void P23_theMainClassesHoldR14() throws Exception {
		assertEquals(List.of(), onMain("R14"));
	}

	@Test
	void P24_aShellClassOtherThanTheOwnerThatLogsBreaksR14() {
		List<String> v = closing(ShellLogs.class);
		assertTrue(names(v, "R14 shell", "ShellLogs", "org.tzi.use.util.Log"), v.toString());
	}
}
