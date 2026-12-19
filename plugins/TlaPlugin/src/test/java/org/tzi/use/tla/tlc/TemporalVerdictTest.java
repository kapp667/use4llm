package org.tzi.use.tla.tlc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;

/** Claim C8 of U4: the verdict that TLC's tool-mode text gives for a violated temporal property. */
class TemporalVerdictTest {
	@Test
	void C8_twoViolatedPropertiesAreOneVerdictNamingBoth() {
		TlcVerdict verdict = Out.ok(TlcRunner.parse(Env.resource("tlc/TemporalPlural.out"), "Counter"));
		PropertyViolated violated = assertInstanceOf(PropertyViolated.class, verdict, verdict.toString());
		assertEquals("Eventually_Counter_isTwo, LeadsTo_Counter_isZero_isTwo", String.join(", ", violated.names()));
	}

	@Test
	void C8_oneViolatedPropertyIsAVerdictNamingIt() {
		TlcVerdict verdict = Out.ok(TlcRunner.parse(Env.resource("tlc/TemporalSingular.out"), "Counter"));
		assertEquals("Eventually_Counter_isTwo", String.join(", ", assertInstanceOf(PropertyViolated.class, verdict, verdict.toString()).names()));
	}
}
