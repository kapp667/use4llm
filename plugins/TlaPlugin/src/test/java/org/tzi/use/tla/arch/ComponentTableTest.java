package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.model.Generated;

class ComponentTableTest {
	private static ComponentRow row(List<ComponentRow> rows, String name) {
		return rows.stream().filter(r -> r.name().equals(name)).findFirst().orElseThrow(() -> new AssertionError("no row " + name));
	}

	private static void assertTheSevenComponentsOfTheShape(List<ComponentRow> rows) {
		assertEquals(Set.of("shell", "read", "slice", "core", "store", "tlc", "api"), rows.stream().map(ComponentRow::name).collect(Collectors.toSet()));
		assertEquals(7, rows.size());
		assertEquals(Set.of("org.tzi.use.tla.read.ModelReader", "org.tzi.use.tla.core.TlaGenerator",
				"org.tzi.use.tla.store.SpecWriter", "org.tzi.use.tla.tlc.TlcRunner"), row(rows, "shell").portsUsed());
		assertEquals(Set.of("org.tzi.use.runtime..", "org.tzi.use.main..", "org.tzi.use.util.Log", "org.tzi.use.util.USEWriter"), row(rows, "shell").mayUse());
		assertEquals(Set.of("org.tzi.use.uml..", "org.tzi.use.main..", "com.google.common.base.Optional"), row(rows, "read").mayUse());
		assertEquals("org.tzi.use.tla.read", row(rows, "read").pkg());
		assertEquals(Set.of("org.tzi.use.tla.read.slice.Slicer"), row(rows, "read").portsUsed());
		assertEquals("org.tzi.use.tla.read.slice", row(rows, "slice").pkg());
		for (String name : List.of("slice", "core", "store", "tlc", "api")) {
			assertEquals(Set.of(), row(rows, name).mayUse(), name);
			assertEquals(Set.of(), row(rows, name).portsUsed(), name);
		}
	}

	@Test
	void theCommittedTableHasTheSevenComponentsOfTheShape() {
		assertTheSevenComponentsOfTheShape(ComponentTable.load());
	}

	@Test
	void theTableGeneratedFromTheModelHasTheSameSevenRowsAsTheCommittedOne() {
		List<ComponentRow> generated = ComponentTable.parse(Generated.ofCommittedModel().file("src/test/resources/components.tsv"));
		assertTheSevenComponentsOfTheShape(generated);
		for (ComponentRow row : ComponentTable.load()) {
			assertEquals(row, row(generated, row.name()));
		}
	}

	@Test
	void theCommittedRowsAreSortedByComponentName() {
		List<String> names = ComponentTable.load().stream().map(ComponentRow::name).toList();
		assertEquals(names.stream().sorted().toList(), names);
	}

	@Test
	void aMalformedRowIsRefused() {
		String header = "component\tpackage\tports_used\tmay_use\n";
		assertThrows(IllegalArgumentException.class, () -> ComponentTable.parse(header + "core\torg.tzi.use.tla.core\t\n"));
		assertThrows(IllegalArgumentException.class, () -> ComponentTable.parse("core\torg.tzi.use.tla.core\t\t\n"));
		assertThrows(IllegalArgumentException.class, () -> ComponentTable.parse(header + "\torg.tzi.use.tla.core\t\t\n"));
	}
}
