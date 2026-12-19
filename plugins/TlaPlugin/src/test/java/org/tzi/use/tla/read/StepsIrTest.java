package org.tzi.use.tla.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tzi.use.tla.support.Steps.code;
import static org.tzi.use.tla.support.Steps.find;
import static org.tzi.use.tla.support.Steps.stepOp;
import static org.tzi.use.tla.support.Steps.withOp;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;

/**
 * Claims L1 to L11 of lot A: the intermediate model that ReadTestPort returns, read through the record components
 * that the spec's section 2.1 names. The IR types are nested in Ir, the references in org.tzi.use.tla.api.
 */
class StepsIrTest {
	static Ir.CallStep call(LoweredModel lowered, String cls, String op) {
		return lowered.model().actions().stream().filter(a -> a instanceof Ir.CallStep)
				.map(a -> (Ir.CallStep) a).filter(c -> c.op().cls().name().equals(cls) && c.op().name().equals(op))
				.findFirst().orElseThrow(() -> new AssertionError("no call step " + cls + "::" + op));
	}

	static List<Ir.Stmt> stmts(Ir.CallStep call) {
		assertEquals(1, call.body().steps().size(), "a U3 body holds exactly one step");
		return call.body().steps().get(0).stmts();
	}

	private static LoweredModel copy() {
		return Out.ok(Steps.read(Models.compile(Env.resource("models/probe-soil-steps.use")), new NoConstants(), Set.of()));
	}

	private static String op(Enum<?> e) {
		return e.name();
	}

	@Test
	void L1_probeConstantsLowersWithItsConstantsAssumesPoolAttributeAndActions() {
		LoweredModel lowered = Out.ok(Steps.read(Models.compile(Env.model("b/probe-constants.use")), Steps.constProbe(3, 1, 2), Set.of()));
		Ir.Model m = lowered.model();
		assertEquals("ConstProbe", m.useName());
		assertEquals(List.of("N", "K"), m.constants().stream().map(Ir.Constant::name).toList());
		assertInstanceOf(Ir.IntT.class, m.constants().get(0).type());
		assertEquals(3L, ((Number) assertInstanceOf(Ir.IntLit.class, m.constants().get(0).value()).value()).longValue());
		assertInstanceOf(Ir.SetT.class, m.constants().get(1).type());
		assertEquals(2, assertInstanceOf(Ir.SetLit.class, m.constants().get(1).value()).elements().size());
		assertEquals(List.of("Positive", "InRange"), m.assumes().stream().map(Ir.Assume::name).toList());
		assertEquals(1, m.state().pools().size());
		assertEquals("Counter", m.state().pools().get(0).cls().name());
		assertEquals(1, m.state().pools().get(0).size().value());
		assertEquals(1, m.state().attrs().size());
		Ir.AttrVar n = m.state().attrs().get(0);
		assertEquals("n", n.attr().name());
		assertEquals("Counter", n.attr().cls().name());
		assertInstanceOf(Ir.IntT.class, n.type());
		assertEquals(0L, ((Number) ((Ir.IntLit) n.init().orElseThrow()).value()).longValue());
		assertEquals(2, m.actions().size());
		assertEquals("Counter", assertInstanceOf(Ir.CreateStep.class, m.actions().get(0)).cls().name());
		Ir.CallStep tick = assertInstanceOf(Ir.CallStep.class, m.actions().get(1));
		assertEquals("Counter::tick", tick.op().toString());
		assertEquals(1, tick.pres().size());
		Ir.Compare below = assertInstanceOf(Ir.Compare.class, tick.pres().get(0));
		assertEquals("LT", op(below.op()));
		assertEquals(1, stmts(tick).size());
		assertInstanceOf(Ir.AssignAttr.class, stmts(tick).get(0));
		assertEquals(List.of("Listed"), m.invariants().stream().map(Ir.Invariant::name).toList());
		assertTrue(m.init().isEmpty());
	}

	@Test
	void L2_aConstantValuedWithoutTheConstantsCommandHoldsItsValue() {
		LoweredModel lowered = Out.ok(Steps.read(Models.compile(Env.model("b/probe-constants.use")), Steps.constProbe(0), Set.of()));
		Ir.Constant n = lowered.model().constants().get(0);
		assertEquals("N", n.name());
		assertEquals(0L, ((Number) assertInstanceOf(Ir.IntLit.class, n.value()).value()).longValue());
	}

	@Test
	void L3_anIfElseLowersToOneIfWithOneAssignmentPerBranch() {
		List<Ir.Stmt> body = stmts(call(copy(), "C", "op_if_else"));
		assertEquals(1, body.size());
		Ir.If branch = assertInstanceOf(Ir.If.class, body.get(0));
		assertInstanceOf(Ir.AttrRead.class, branch.cond());
		assertEquals(1L, ((Number) ((Ir.IntLit) assertInstanceOf(Ir.AssignAttr.class, branch.then().get(0)).value()).value()).longValue());
		assertEquals(2L, ((Number) ((Ir.IntLit) assertInstanceOf(Ir.AssignAttr.class, branch.otherwise().get(0)).value()).value()).longValue());
	}

	@Test
	void L4_aSelfAssignmentIsKeptAsAnAssignmentOfTheAttributeToItself() {
		List<Ir.Stmt> body = stmts(call(copy(), "C", "op_empty_statement"));
		assertEquals(1, body.size());
		Ir.AssignAttr a = assertInstanceOf(Ir.AssignAttr.class, body.get(0));
		assertEquals("n", a.attr().name());
		assertInstanceOf(Ir.AttrRead.class, a.value());
	}

	@Test
	void L5_anEmptyBodyLowersToOneSkip() {
		List<Ir.Stmt> body = stmts(call(Out.ok(Steps.read(withOp("  @tla(step=\"call\")\n  op_empty()\n  begin\n  end\n"))), "C", "op_empty"));
		assertEquals(1, body.size());
		assertInstanceOf(Ir.Skip.class, body.get(0));
	}

	@Test
	void L6_anAssertKeepsItsConditionAndMessage() {
		LoweredModel lowered = Out.ok(Steps.readFile("b/u3a-assert-holds.use"));
		List<Ir.Stmt> body = stmts(call(lowered, "Counter", "tick"));
		assertEquals(2, body.size());
		assertInstanceOf(Ir.AssignAttr.class, body.get(0));
		Ir.Assert a = assertInstanceOf(Ir.Assert.class, body.get(1));
		assertEquals("n stays below the limit", a.message());
		assertEquals("LT", op(assertInstanceOf(Ir.Compare.class, a.cond()).op()));
	}

	@Test
	void L7_anAttributeWithNoInitIsUndefinedAndItsAssertHasTheConditionText() {
		LoweredModel lowered = Out.ok(Steps.readFile("b/u3a-undef.use"));
		Ir.AttrVar m = lowered.model().state().attrs().get(0);
		assertEquals("m", m.attr().name());
		assertTrue(m.init().isEmpty());
		Ir.Assert a = assertInstanceOf(Ir.Assert.class, stmts(call(lowered, "Counter", "probe")).get(0));
		assertTrue(a.message().contains("self.m > 0"), a.message());
	}

	@Test
	void L8_theInitOperationBecomesTheInitCallWithItsStatementsInOrder() {
		LoweredModel lowered = Out.ok(Steps.readFile("b/e3-init.use"));
		Ir.InitCall init = lowered.model().init().orElseThrow();
		assertEquals("World::setup", init.op().toString());
		List<Class<?>> kinds = init.body().steps().get(0).stmts().stream().<Class<?>>map(Object::getClass).toList();
		assertEquals(List.of(Ir.Create.class, Ir.AssignAttr.class, Ir.Create.class, Ir.AssignAttr.class, Ir.LinkInsert.class), kinds);
		Ir.Create first = (Ir.Create) init.body().steps().get(0).stmts().get(0);
		assertEquals("Person", first.cls().name());
		Ir.AssocVar holds = lowered.model().state().assocs().get(0);
		assertEquals("Holds", holds.name());
		assertEquals(0, holds.first().mult().lower());
		assertEquals(1, holds.first().mult().upper().getAsInt());
		assertEquals(0, holds.second().mult().lower());
		assertTrue(holds.second().mult().upper().isEmpty());
	}

	@Test
	void L9_theClockModelLowersWithItsInvariantAndGuardedTick() {
		LoweredModel lowered = Out.ok(Steps.readFile("b/probe-clock.use"));
		assertEquals(List.of("deadline"), lowered.model().invariants().stream().map(Ir.Invariant::name).toList());
		Ir.CallStep tick = call(lowered, "Clock", "tick");
		assertEquals("LT", op(assertInstanceOf(Ir.Compare.class, tick.pres().get(0)).op()));
	}

	@Test
	void L10_twoPreconditionsStayInDeclarationOrder() {
		String text = withOp("  @tla(step=\"call\")\n  op2()\n  begin\n    self.n := self.n + 1\n  end\n  pre first: self.n < 5\n  pre second: self.n >= 0\n");
		Ir.CallStep c = call(Out.ok(Steps.read(text)), "C", "op2");
		assertEquals(2, c.pres().size());
		assertEquals("LT", op(assertInstanceOf(Ir.Compare.class, c.pres().get(0)).op()));
		assertEquals("GE", op(assertInstanceOf(Ir.Compare.class, c.pres().get(1)).op()));
	}

	@Test
	void L11_theFullSoilProbeIsASliceThatRemovesItsRefusedOperationsWithTheirCodes() {
		Outcome<LoweredModel> out = Steps.readFile("b/probe-soil.use");
		Map<String, String> expected = Map.ofEntries(Map.entry("UNKNOWN_TYPE", "C::os"),
				Map.entry("OUTPUT_STATEMENT", "C::op_print"), Map.entry("UNLABELLED_WHILE", "C::op_while_unlabelled"),
				Map.entry("FOR_LOOP", "C::op_for_seq"), Map.entry("UNKNOWN_STATEMENT", "C::op_destroy_object"));
		expected.forEach((c, e) -> assertTrue(find(out, code(c), e) != null, c + " on " + e + " in " + out));
		assertEquals(new org.tzi.use.tla.api.Omitted(org.tzi.use.tla.api.OmitReason.DEAD_DECLARATION),
				Out.ok(out).slice().entries().stream().filter(e -> e.element().toString().equals("Color")).findFirst().orElseThrow().status(), "an enum type is omitted");
		assertTrue(find(out, code("FOR_LOOP"), "C::op_for_set") != null);
		assertTrue(find(out, code("UNKNOWN_STATEMENT"), "C::op_call_unlabelled") != null);
		assertTrue(find(out, code("UNKNOWN_STATEMENT"), "C::op_delete_link") != null);
		assertEquals(null, find(out, code("UNKNOWN_MODEL_ELEMENT"), "C::op_while_labelled"), "a labelled while is lowered");
		assertEquals(null, find(out, code("UNKNOWN_MODEL_ELEMENT"), "C::op_label_only"), "a label alone is lowered");
	}

	@Test
	void R32_withOutputStatementDisabledOpPrintLowersToOneSkip() {
		var model = Models.compile(withOp(stepOp("op_print", "WriteLine('x')")));
		LoweredModel lowered = Out.ok(Steps.read(model, new NoConstants(), Set.of(code("OUTPUT_STATEMENT"))));
		List<Ir.Stmt> body = stmts(call(lowered, "C", "op_print"));
		assertEquals(1, body.size());
		assertInstanceOf(Ir.Skip.class, body.get(0));
	}
}
