package org.tzi.use.tla.core;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.read.ReadTestPort;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;

/** In U1 each core stage throws InternalError("<stage> lands in U3"); claim S5 sees it from the shell. */
class CoreStubsTest {
	private static LoweredModel emptyModel() {
		return Out.ok(ReadTestPort.read(Optional.of(Models.compile("model Empty\n")), new NoConstants(), Set.of()));
	}

	@Test
	void S5_generateThrowsTheInternalErrorOfTheFirstStage() {
		var e = assertThrows(org.tzi.use.tla.api.InternalError.class, () -> TlaGenerator.generate(emptyModel()));
		assertTrue(e.getMessage().contains("lands in U3"), e.getMessage());
	}

	@Test
	void S5_planThrowsToo() {
		var e = assertThrows(org.tzi.use.tla.api.InternalError.class, () -> CoreTestPort.plan(emptyModel(), Set.of()));
		assertTrue(e.getMessage().contains("lands in U3"), e.getMessage());
	}
}
