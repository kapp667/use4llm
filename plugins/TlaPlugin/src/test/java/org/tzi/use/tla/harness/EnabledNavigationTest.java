package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.TlcVerdict;

/** {@code oclIsEnabled()} over the objects that a navigation gives has USE's verdict. */
class EnabledNavigationTest {
	/** A plugin that quantifies over all workers, not over the navigation, is violated later: after {@code steps} steps. */
	private static void assertAllWorkersDiffer(String model, String range, String invariant, int steps) {
		ProgramChange all = ClaimScript.modelEdit("EnabledOverAllObjects", model, range, "Worker.allInstances()");
		TlcVerdict verdict = ClaimScript.broken(model, all).orElseThrow();
		InvariantViolated violated = assertInstanceOf(InvariantViolated.class, verdict, verdict.toString());
		assertEquals(invariant, violated.name());
		assertEquals(steps + 1, violated.trace().size(), violated.trace().toString());
	}

	/** USE asks each worker whether it can step, and reports the contract that such a step breaks. */
	private static void assertEnabledStopsForTheContract(String model) {
		ClaimScript.of(model).assertStopsForTheContractThatUseReports();
	}

	@Test
	void E1_anExistsOverANavigationIsViolatedWhenNoLinkedWorkerCanStep() {
		String model = "enabled/enabled-navigation";
		ClaimScript.withExitCode(model).assertViolated(1, "SomeOne");
		assertAllWorkersDiffer(model, "self.staff", "SomeOne", 2);
	}

	@Test
	void E2_aForAllOverANavigationHolds() {
		ClaimScript.withExitCode("enabled/enabled-forall").assertPass(4);
	}

	@Test
	void E3_selectAndRejectOfANavigationHold() {
		String model = "enabled/enabled-select";
		ClaimScript.of(model).assertPass(4);
		assertAllWorkersDiffer(model, "self.staff->reject(w | w.k = 0)", "Busy", 0);
	}

	@Test
	void E4_aNamedContextVariableNavigates() {
		String model = "enabled/enabled-named";
		ClaimScript.of(model).assertViolated(1, "Free");
		assertAllWorkersDiffer(model, "h.staff", "Free", 2);
	}

	@Test
	void E5_anUndefinedRangeIsViolatedInTheFirstState() {
		String model = "enabled/enabled-of-undefined";
		ClaimScript.of(model).assertViolated(0, "Lost");
		assertAllWorkersDiffer(model, "self.w.hub.staff", "Lost", 2);
	}

	@Test
	void E6_enabledOfACallWithAFalsePreconditionStopsTheRun() {
		assertEnabledStopsForTheContract("enabled/call-enabled-pre");
	}

	/** USE rejects Live in the first state, before any step reaches the call, so the invariant is the report. */
	@Test
	void E6_enabledOfACallThatUseRefusesInTheFirstStateIsFalse() {
		ClaimScript.withExitCode("enabled/call-enabled-pre-initial").assertViolated(0, "Live");
	}

	@Test
	void E7_enabledInAnEqualityStaysRefused() {
		ClaimScript claim = ClaimScript.of("enabled/refuse-enabled-in-equality");
		claim.assertUseAccepts();
		assertEquals(List.of(), claim.useErrors(), claim.run().transcript());
		claim.assertPartialPass();
		claim.assertRemoved("Hub::Agree", "code", "ENABLED_OUTSIDE_INVARIANT");
	}
}
