package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Judged;

/**
 * No precondition is ignored by the generated spec. Each claim runs the calls and USE's own check, then {@code tla -check}
 * on the same model: what USE refuses is never a pass.
 */
class PreconditionTest {
	private static final String QUERY_REFUSED = "Error: tla: EVALUATION_ERROR C::f: precondition never failed";

	/** Two objects of C that a step moves from x = 0 to x = 2, with a query f. */
	private static Judged query(String precondition, String invariant) {
		return Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="2")
				class C
				attributes
				  x : Integer init: 0
				  u : Integer
				operations
				  setup()
				  begin
				    declare d : C;
				    d := new C
				  end
				  @tla(step="call")
				  bump()
				  begin
				    self.x := self.x + 1
				  end
				    pre small: self.x < 2
				  f() : Integer = 0
				    pre never: %s
				end
				constraints
				context C inv Lt: %s
				""".formatted(precondition, invariant), "!new C('p')", "!new C('q')", "!p.x := 0", "!q.x := 0", "!p.bump()", "check");
	}

	/** A process P that calls the procedure go in step A, then writes y in step B. */
	private static Judged procedure(String goBody, String precondition, String... state) {
		return Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="3")
				class C
				attributes
				  x : Integer init: 0
				operations
				  setup()
				  begin
				    declare d : C, q : P;
				    d := new C; q := new P
				  end
				end
				@tla(objects="1")
				class P
				attributes
				  y : Integer init: 0
				operations
				  process run()
				  begin
				    label A: self.go(); label B: self.y := 1
				  end
				  go()
				  begin
				    %s
				  end
				%s
				end
				constraints
				context P inv Lt: self.y < 5
				""".formatted(goBody, precondition), state);
	}

	private static final String NEW_P = "!new P('q')";
	private static final String NEW_C = "!new C('c')";

	@Test
	void P1_aPreconditionOfTheInitOperationThatIsNotTrueStopsTheRun() {
		Judged run = Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="2")
				class C
				attributes
				  x : Integer init: 0
				operations
				  setup()
				  begin
				    declare d : C;
				    d := new C
				  end
				    pre never: self.x = 9
				  @tla(step="call")
				  bump()
				  begin
				    self.x := self.x + 1
				  end
				    pre small: self.x < 2
				end
				constraints
				context C inv Lt: self.x < 9
				""", "!new C('p')", "!p.setup()", "c", "check");
		assertTrue(run.run().matching("never").stream().anyMatch(l -> !l.startsWith("Error: tla:")),
				"USE refuses the call\n" + run.run().transcript());
		run.assertStops("Error: tla: EVALUATION_ERROR C::setup: assertion 'precondition never' failed", 14);
	}

	/** USE's check does not accept the invariant, and the run stops at the refused query. */
	private static void assertQueryStops(Judged run) {
		assertEquals(List.of("Lt"), Judged.rejected(run.run()), "USE's check\n" + run.run().transcript());
		run.assertStops(QUERY_REFUSED, 14);
	}

	@Test
	void P2_aQueryWithAFalsePreconditionStopsTheRun() {
		assertQueryStops(query("self.x < 1", "self.f() < 5"));
	}

	@Test
	void P3_aQueryWithAnUndefinedPreconditionStopsTheRun() {
		assertQueryStops(query("self.u > 0", "self.f() < 5"));
	}

	@Test
	void P4_aRefusedQueryInALetValueThatTheBodyDoesNotReadStopsTheRun() {
		assertQueryStops(query("self.x > 9", "let v = self.f() in self.x < 5"));
	}

	@Test
	void P5_aQueryWithATruePreconditionPasses() {
		query("self.x >= 0", "self.f() < 5").assertPassAsInUse();
	}

	@Test
	void P6_aProcedureWithAFalsePreconditionBlocksTheProcess() {
		// USE pauses at the refused call until `c' unwinds it.
		Judged run = procedure("label G: self.y := 5", "    pre never: self.y = 9", NEW_P, NEW_C, "step q", "c", "check");
		assertEquals(List.of(), Judged.rejected(run.run()), "USE's check\n" + run.run().transcript());
		run.assertStops("Error: tla: DEADLOCK after 0 steps", 11);
	}

	@Test
	void P7_aRefusedQueryInTheArgumentOfIncludingStopsTheRun() {
		assertQueryStops(query("self.x > 9", "Set{1}->including(self.f())->size() > 0"));
	}

	@Test
	void P8_aProcedureWithATruePreconditionRuns() {
		procedure("label G: self.y := 5", "    pre ok: self.y = 0", NEW_P, NEW_C, "step q", "step q", "check")
				.assertViolatedAsInUse(2);
	}

	@Test
	void P9_aReusedCallRecordStartsWithFreshVariables() {
		Judged.of("""
				@tla(init="C::setup", invariants="every-state")
				model M
				@tla(objects="2")
				class C
				attributes
				  x : Integer init: 0
				operations
				  setup()
				  begin
				    declare d : C;
				    d := new C
				  end
				  @tla(calls="1 reuse")
				  bump()
				  begin
				    declare v : Integer;
				    if v.isUndefined() then v := 1 else self.x := 5 end; label L: self.x := self.x
				  end
				end
				constraints
				context C inv Lt: self.x < 5
				""", "!new C('p')", "!new C('q')", "!p.x := 0", "!q.x := 0", "!p.bump()", "!p.bump()", "check").assertPassAsInUse();
	}

	@Test
	void P10_aProcedureThatBreaksALabellingRuleOfUseLeavesTheSlice() {
		Judged run = Judged.of(Env.resource("models/refuse-label-after-if.use"), NEW_P, NEW_C, "step q", "check");
		assertEquals(List.of(), Judged.rejected(run.run()), "USE undoes the step\n" + run.run().transcript());
		String output = run.run().transcript();
		assertTrue(output.contains("slice removed=P::run(depends P::go),P::go(UNKNOWN_STATEMENT)"), output);
		assertEquals(1, run.errors().size(), output);
		assertTrue(run.errors().get(0).startsWith("Error: tla: ONLY_INITIAL_STATES M: "), output);
	}
}
