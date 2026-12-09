package org.tzi.use.tla.read;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.tzi.use.uml.mm.MModel;

/**
 * Claim L14. Every public accessor of MModel that returns a Collection or a Map has a row of the spec's section 2.2.
 * A USE upgrade that adds an accessor fails here until StateLowering's table gets a row for it.
 * The table in StateLowering has no seam that a test may name, so this test holds the row of each accessor itself.
 */
class AllowListTest {
	private static final Map<String, String> ROW = Map.ofEntries(
			Map.entry("getImportedModels", "A1"), Map.entry("dataTypes", "A2"), Map.entry("getDataTypesIncludingImports", "A2"),
			Map.entry("getSignals", "A3"), Map.entry("getSignalsIncludingImports", "A3"),
			Map.entry("enumTypes", "A4"), Map.entry("getEnumTypesIncludingImports", "A4"),
			Map.entry("classes", "A5"), Map.entry("getClassesIncludingImports", "A5"), Map.entry("classifiers", "A5"),
			Map.entry("getClassifiersIncludingImports", "A5"), Map.entry("generalizationGraph", "A5"),
			Map.entry("getAssociationClassesOnly", "A7"), Map.entry("associations", "A7"),
			Map.entry("getAssociationsIncludingImports", "A7"), Map.entry("getAssociationsBetweenClasses", "A7"),
			Map.entry("getAllAssociationsBetweenClasses", "A7"),
			Map.entry("prePostConditions", "A8"), Map.entry("preConditions", "A8"), Map.entry("postConditions", "A8"),
			Map.entry("classInvariants", "A9"), Map.entry("getClassInvariantsIncludingImports", "A9"),
			Map.entry("modelClassInvariants", "A9"), Map.entry("allClassInvariants", "A9"),
			Map.entry("getLoadedClassInvariants", "A12"),
			Map.entry("constants", "A10"), Map.entry("assumptions", "A11"), Map.entry("refinement", "A13"));

	@Test
	void L14_everyCollectionOrMapAccessorOfMModelHasARowOfTheAllowList() {
		TreeSet<String> missing = new TreeSet<>();
		for (Method m : MModel.class.getMethods()) {
			boolean accessor = Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers())
					&& m.getName().compareTo("set") != 0 && !m.getName().startsWith("set") && !m.getName().startsWith("add")
					&& !m.getName().startsWith("remove") && m.getDeclaringClass() == MModel.class
					&& (Collection.class.isAssignableFrom(m.getReturnType()) || Map.class.isAssignableFrom(m.getReturnType())
							|| m.getReturnType().getSimpleName().equals("DirectedGraph"));
			if (accessor && !ROW.containsKey(m.getName())) {
				missing.add(m.getName());
			}
		}
		assertEquals(new TreeSet<String>(), missing, "accessors with no row in the allow-list of section 2.2");
	}
}
