package org.tzi.use.tla.core;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantScope;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.ModelSettings;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.Slice;

/** In U1 each core stage throws PluginError("<stage> lands in U3"). Since U16 no input from the read port reaches it. */
class CoreStubsTest {
	/** The read port refuses a model with no class, so the input of the core is built by hand. */
	private static LoweredModel emptyModel() {
		Ir.Model model = new Ir.Model("Empty", List.of(), List.of(), new Ir.StateShape(List.of(), List.of(), List.of()), Optional.empty(), List.of(), List.of(),
				List.of(), Optional.empty());
		ModelSettings modelSettings = new ModelSettings(Optional.empty(), InvariantScope.EVERY_STATE, Map.of(), Map.of(), Optional.empty(), Optional.empty());
		return new LoweredModel(model, new Settings(modelSettings, Map.of(), Map.of(), Map.of(), List.of()), new Slice(List.of(), List.of()));
	}

	@Test
	void S5_generateThrowsTheInternalErrorOfTheFirstStage() {
		var e = assertThrows(org.tzi.use.tla.api.PluginError.class, () -> TlaGenerator.generate(emptyModel()));
		assertTrue(e.getMessage().contains("lands in U3"), e.getMessage());
	}

	@Test
	void S5_planThrowsToo() {
		var e = assertThrows(org.tzi.use.tla.api.PluginError.class, () -> CoreTestPort.plan(emptyModel(), Set.of()));
		assertTrue(e.getMessage().contains("lands in U3"), e.getMessage());
	}
}
