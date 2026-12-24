package org.tzi.use.tla.arch;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.lang.ArchRule;
import java.util.List;

/** R1 to R6 of the plugin's architecture. */
final class ArchitectureRules {
	private ArchitectureRules() {
	}

	/** R1: every class sits in the package of a component. */
	static ArchRule inAComponent(List<ComponentRow> rows) {
		String[] packages = rows.stream().map(ComponentRow::pkg).toArray(String[]::new);
		return classes().should().resideInAnyPackage(packages).allowEmptyShould(true);
	}

	/** R2 without allowEmptyShould, to show that ArchUnit fails an empty rule. */
	static ArchRule onlyAllowedStrict(ComponentRow row) {
		return classes().that().resideInAPackage(row.pkg()).should().onlyDependOnClassesThat(ComponentTable.allowedFor(row));
	}

	/** R2: one rule per row. */
	static ArchRule onlyAllowed(ComponentRow row) {
		return onlyAllowedStrict(row).allowEmptyShould(true);
	}

	/** R3: components form no cycle. */
	static ArchRule componentsFreeOfCycles() {
		return slices().matching("org.tzi.use.tla.(*)..").should().beFreeOfCycles().allowEmptyShould(true);
	}

	private static DescribedPredicate<JavaClass> isTestPort() {
		List<String> ports = ArchParameters.load().testPorts();
		return new DescribedPredicate<>("a test port") {
			@Override
			public boolean test(JavaClass c) {
				String n = c.getName();
				return ports.stream().anyMatch(port -> isPort(n, port));
			}
		};
	}

	private static boolean isPort(String name, String port) {
		return name.equals(port) || name.startsWith(port + "$");
	}

	/** R4: only a test port uses a test port. */
	static ArchRule noTestPortInMain() {
		return noClasses().that(not(isTestPort())).should().dependOnClassesThat(isTestPort()).allowEmptyShould(true);
	}

	/**
	 * R5: only the USE adapter and the shell use USE. The packages are exact: a table pattern "p.." names the package p
	 * alone, so a subpackage such as the slicer's does not inherit the permission.
	 */
	static ArchRule useOnlyInAdapterAndShell() {
		String[] exact = ArchParameters.load().useAllowed().stream().map(p -> p.endsWith("..") ? p.substring(0, p.length() - 2) : p)
				.toArray(String[]::new);
		return noClasses().that().resideOutsideOfPackages(exact)
				.should().dependOnClassesThat(resideInAPackage("org.tzi.use..").and(not(resideInAPackage("org.tzi.use.tla.."))))
				.allowEmptyShould(true);
	}

	/** R6: javac inlines a constant, so a constant of a primitive or String type may only be declared in api. */
	static ArchRule constantsOnlyInApi() {
		DescribedPredicate<JavaField> primitiveOrString = new DescribedPredicate<>("have a primitive or String type") {
			@Override
			public boolean test(JavaField f) {
				return f.getRawType().isPrimitive() || f.getRawType().isEquivalentTo(String.class);
			}
		};
		return fields().that().arePublic().and().areStatic().and().areFinal().and(primitiveOrString)
				.should().beDeclaredInClassesThat().resideInAPackage(ArchParameters.load().constantsIn()).allowEmptyShould(true);
	}

	/** Every rule that applies to a set of classes, by name. R2 has one rule per row, keyed "R2 <component>". */
	static java.util.Map<String, ArchRule> all(List<ComponentRow> rows) {
		var map = new java.util.LinkedHashMap<String, ArchRule>();
		map.put("R1", inAComponent(rows));
		rows.forEach(row -> map.put("R2 " + row.name(), onlyAllowed(row)));
		map.put("R3", componentsFreeOfCycles());
		map.put("R4", noTestPortInMain());
		map.put("R5", useOnlyInAdapterAndShell());
		map.put("R6", constantsOnlyInApi());
		return map;
	}
}
