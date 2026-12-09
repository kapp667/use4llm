package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ComponentTableTest {
	@Test
	void theCommittedTableHasTheSixComponentsOfTheShape() {
		List<ComponentRow> rows = ComponentTable.load();
		assertEquals(List.of("shell", "read", "core", "store", "tlc", "api"), rows.stream().map(ComponentRow::name).toList());
		ComponentRow shell = rows.get(0);
		assertEquals(Set.of("org.tzi.use.tla.read.ModelReader", "org.tzi.use.tla.core.TlaGenerator",
				"org.tzi.use.tla.store.SpecWriter", "org.tzi.use.tla.tlc.TlcRunner"), shell.portsUsed());
		assertEquals(Set.of("org.tzi.use.uml..", "org.tzi.use.main.."), rows.get(1).mayUse());
		assertEquals(Set.of(), rows.get(2).mayUse());
	}

	@Test
	void aMalformedRowIsRefused() {
		String header = "component\tpackage\tports_used\tmay_use\n";
		assertThrows(IllegalArgumentException.class, () -> ComponentTable.parse(header + "core\torg.tzi.use.tla.core\t\n"));
		assertThrows(IllegalArgumentException.class, () -> ComponentTable.parse("core\torg.tzi.use.tla.core\t\t\n"));
		assertThrows(IllegalArgumentException.class, () -> ComponentTable.parse(header + "\torg.tzi.use.tla.core\t\t\n"));
	}
}
