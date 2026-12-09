package org.tzi.use.tla.arch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;

/** The parameters of R4, R5 and R6 come from arch-rules.tsv, which the self-model generates. */
class ArchRulesTableTest {
	@Test
	void theCommittedTableNamesTheTestPortsTheUseUsersAndTheConstantsHome() {
		assertEquals(Env.resource("selfmodel/expected-arch-rules.tsv"), Env.resource("arch-rules.tsv"));
	}

	@Test
	void archParametersLoadsTheTableForTheArchitectureRules() throws Exception {
		Class<?> parameters = Class.forName("org.tzi.use.tla.arch.ArchParameters");
		Method load = parameters.getDeclaredMethod("load");
		assertTrue(Modifier.isStatic(load.getModifiers()), "ArchParameters.load() is static");
		assertTrue(load.invoke(null) != null, "ArchParameters.load() returns the parameters");
	}
}
