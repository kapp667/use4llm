package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.XModel;

/**
 * USE undoes an init operation when it refuses one of its statements, so the run has no state to start from and must stop.
 * Each claim runs the init operation and USE's own check, then {@code tla -check} on the same model.
 */
class RefusedInitTest {
	private static final String LINK_EXISTS = "Error: Link `B' between (c,c) already exist.";

	/** The model with the association B, whose init operation runs this body. */
	private static XModel setup(String invariant, String body) {
		return XModel.of("I: " + invariant).withSetup(body).withLinks(1);
	}

	/** USE refuses the init call with this line and then rejects I, and the run stops at the same statement. */
	private static void assertStopsWhereUseRefuses(String body, String useLine, String cause) {
		Judged run = setup("self.x <> 0", body).judged();
		assertEquals(1, run.run().matching(useLine).size(), "USE refuses the call\n" + run.run().transcript());
		run.assertRejects("I").assertStops("Error: tla: EVALUATION_ERROR C::setup: " + cause, 14);
	}

	@Test
	void I1_aSecondInsertOfOneLinkStopsTheRun() {
		assertStopsWhereUseRefuses("self.x := 1; insert (self, self) into B; insert (self, self) into B", LINK_EXISTS,
				"insert of a link that exists into B");
	}

	@Test
	void I2_aSecondInsertOfOneLinkThroughALocalStopsTheRun() {
		assertStopsWhereUseRefuses("declare d : C; self.x := 1; d := self; insert (self, self) into B; insert (d, self) into B",
				LINK_EXISTS, "insert of a link that exists into B");
	}

	@Test
	void I3_anInsertOfAnUndefinedObjectStopsTheRun() {
		assertStopsWhereUseRefuses("self.x := 1; insert (self.o, self) into B",
				"Error: The value of rValue `self.o' is undefined.", "insert of an undefined object into B");
	}

	@Test
	void I4_anAssignmentToAnUndefinedObjectStopsTheRun() {
		assertStopsWhereUseRefuses("self.x := 1; self.o.x := 2", "Error: The value of expression `self.o' is undefined.",
				"assignment to x of an undefined object");
	}

	@Test
	void I5_insertsOfTwoDifferentLinksRun() {
		XModel.of("I: self.x < 1")
				.withSetup("declare d : C; d := new C; insert (self, d) into B; insert (d, self) into B")
				.withLinks(2)
				.bumped()
				.assertRejects("I")
				.assertStops("Error: tla: INVARIANT_VIOLATED I after 1 steps", 12);
	}
}
