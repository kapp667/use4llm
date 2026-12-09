package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.EvaluationResult;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.ApiUsesGenerator;
import org.tzi.use.tla.core.CoreCallsTestPort;
import org.tzi.use.tla.core.CoreNamesUse;
import org.tzi.use.tla.core.CoreReadsConstant;
import org.tzi.use.tla.core.CoreUsesReader;
import org.tzi.use.tla.core.CoreUsesUse;
import org.tzi.use.tla.read.ReadUsesLookalike;
import org.tzi.use.tla.shell.ShellUsesPort;
import org.tzi.use.tla.shell.ShellUsesProgram;
import org.tzi.use.tla.shell.ShellUsesSystem;
import org.tzi.use.tla.shell.ShellUsesTestPort;
import org.tzi.use.tla.shell.ShellWildcard;
import org.tzi.use.tla.store.StoreConst;
import org.tzi.use.tla.store.StoreUsesTlc;
import org.tzi.use.tla.tlc.TlcUsesStore;
import org.tzi.use.tla.util.Stray;

/** The 15 fixture cases of the shape (13) and of the spec (2). Fixtures are compiled with the tests, never packed. */
class ArchitectureCaseTest {
	private static final List<ComponentRow> ROWS = ComponentTable.load();

	private record Verdict(Set<String> failed, String details) {
	}

	private static Verdict run(Class<?>... classes) {
		JavaClasses imported = new ClassFileImporter().importClasses(classes);
		Set<String> failed = new LinkedHashSet<>();
		StringBuilder details = new StringBuilder();
		ArchitectureRules.all(ROWS).forEach((name, rule) -> {
			EvaluationResult result = rule.evaluate(imported);
			if (result.hasViolation()) {
				failed.add(name);
				result.getFailureReport().getDetails().forEach(d -> details.append(d).append('\n'));
			}
		});
		for (ComponentRow row : ROWS) {
			EvaluationResult result = ArchitectureRules.onlyAllowed(row).evaluate(imported);
			if (result.hasViolation()) {
				failed.add("R2");
				result.getFailureReport().getDetails().forEach(d -> details.append(d).append('\n'));
			}
		}
		return new Verdict(failed, details.toString());
	}

	private static void expect(Verdict v, Set<String> rules, String dependency) {
		assertTrue(v.failed().containsAll(rules), "expected " + rules + " to fail, failed: " + v.failed() + "\n" + v.details());
		assertTrue(v.details().contains(dependency), "details should name " + dependency + ":\n" + v.details());
	}

	@Test
	void case02_aPortTheTableAllowsGivesNoViolation() {
		Verdict v = run(ShellUsesPort.class);
		assertEquals(Set.of(), v.failed(), v.details());
	}

	@Test
	void case03_aPublicCoreTypeBehindThePortIsRefused() {
		expect(run(ShellUsesProgram.class), Set.of("R2"), "Program");
	}

	@Test
	void case04_aComponentThatUsesNoPortIsRefused() {
		expect(run(CoreUsesReader.class), Set.of("R2"), "ModelReader");
	}

	@Test
	void case05_useInTheCoreIsRefusedByR2AndR5() {
		expect(run(CoreUsesUse.class), Set.of("R2", "R5"), "MModel");
	}

	@Test
	void case06_aFullyQualifiedNameIsSeenLikeAnImport() {
		expect(run(CoreNamesUse.class), Set.of("R2", "R5"), "MModel");
	}

	@Test
	void case07_useModelInTheShellIsRefused() {
		expect(run(ShellUsesSystem.class), Set.of("R2"), "MSystem");
	}

	@Test
	void case08_aTestPortInMainCodeIsRefusedByR2AndR4() {
		expect(run(ShellUsesTestPort.class), Set.of("R2", "R4"), "CoreTestPort");
	}

	@Test
	void case09_aTestPortUsedFromItsOwnPackageIsRefusedByR4() {
		expect(run(CoreCallsTestPort.class), Set.of("R4"), "CoreTestPort");
	}

	@Test
	void case10_aPackageThatStartsLikeAnAllowedOneIsRefused() {
		expect(run(ReadUsesLookalike.class), Set.of("R2"), "Lookalike");
	}

	@Test
	void case11_aWildcardImportFailsOnTheClassTheCodeUses() {
		expect(run(ShellWildcard.class), Set.of("R2"), "Program");
	}

	@Test
	void case12_aPackageWithNoComponentIsRefusedByR1() {
		expect(run(Stray.class), Set.of("R1"), "Stray");
	}

	@Test
	void case13a_thePortTypesMayNotUseAComponent() {
		expect(run(ApiUsesGenerator.class), Set.of("R2"), "TlaGenerator");
	}

	@Test
	void case13b_aCycleBetweenStoreAndTlcIsRefusedByR3() {
		Verdict v = run(StoreUsesTlc.class, TlcUsesStore.class, org.tzi.use.tla.tlc.TlcRunner.class, org.tzi.use.tla.store.SpecWriter.class);
		assertTrue(v.failed().contains("R3"), "failed: " + v.failed() + "\n" + v.details());
		String names = v.details();
		assertTrue(names.contains("store") && names.contains("tlc"), names);
	}

	@Test
	void case14_anEmptyRuleFailsWithoutAllowEmptyShould() {
		ComponentRow core = ROWS.stream().filter(r -> r.name().equals("core")).findFirst().orElseThrow();
		JavaClasses imported = new ClassFileImporter().importClasses(org.tzi.use.tla.read.ModelReader.class);
		AssertionError e = assertThrows(AssertionError.class, () -> ArchitectureRules.onlyAllowedStrict(core).check(imported));
		assertTrue(e.getMessage().contains("failed to check any classes"), e.getMessage());
		ArchitectureRules.onlyAllowed(core).check(imported);
	}

	@Test
	void case15_aConstantJavacInlinesIsInvisibleToR2ButR6RefusesItsDeclaration() {
		Verdict v = run(StoreConst.class, CoreReadsConstant.class);
		assertEquals(Set.of("R6"), v.failed(), v.details());
		assertTrue(v.details().contains("HEADER"), v.details());
		Verdict reader = run(CoreReadsConstant.class);
		assertEquals(Set.of(), reader.failed(), "the reader alone shows no dependency: " + reader.details());
	}
}
