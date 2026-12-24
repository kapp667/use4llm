package org.tzi.use.tla.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.RemovedByCode;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Gen;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;

/** Claims C6 to C8 of the U18a spec, and C6', C14 and C15 of its round 2: the module text of a settings step with and without a parameter. */
class EmitterTest {
	private static final String POOL = "{Lamp_Pool[i] : i \\in 1..Len(Lamp_Pool)}";

	/** The spec of a model whose steps are all read: a removal of a step fails with its reason. */
	private static GeneratedSpec spec(String useText) {
		LoweredModel lowered = Out.ok(Steps.read(useText));
		List<List<String>> removed = lowered.slice().entries().stream().filter(e -> e.status() instanceof RemovedByCode)
				.flatMap(e -> ((RemovedByCode) e.status()).causes().toList().stream()).map(Refusal::args).toList();
		assertEquals(List.of(), removed, "nothing is removed from the slice");
		return Out.ok(Gen.generate(lowered));
	}

	@Test
	void C6_aStepWithParametersIsAnOperatorOverSelfAndItsArgumentsAppliedByNext() {
		GeneratedSpec spec = spec(Env.resource("models/u18a-bool-int.use"));
		String module = Gen.module(spec);
		assertTrue(Gen.operator(module, "Lamp_set").startsWith(
				"Lamp_set(self, p__b, p__k) == (self \\in Lamp) /\\ (p__b \\in {FALSE, TRUE, Undef}) /\\ (p__k \\in {1}) /\\ "),
				Gen.operator(module, "Lamp_set"));
		assertTrue(module.contains("Next == Lamp_new \\/ (\\E self \\in " + POOL
				+ " : \\E p__b \\in {FALSE, TRUE, Undef} : \\E p__k \\in {1} : Lamp_set(self, p__b, p__k))"), module);
		assertEquals(List.of("Lamp_new", "Lamp_set"), spec.actions());
		assertEquals("Lamp::set", spec.sources().get("Lamp_set").toString());
		assertFalse(Gen.operator(module, "Lamp_set").contains("\\E self \\in Lamp :"), Gen.operator(module, "Lamp_set"));
		assertFalse(Gen.operator(module, "Next").contains("\\E self \\in Lamp :"), Gen.operator(module, "Next"));
		assertEquals(0, Gen.sany(spec).exit(), Gen.sany(spec).output());
	}

	/** Declared as (x, a), so the argument order of the operator is neither alphabetical nor a hash order. */
	@Test
	void C14_theOperatorAndNextListTheArgumentsInDeclarationOrder() {
		GeneratedSpec spec = spec(Env.resource("models/u18a-order.use"));
		String module = Gen.module(spec);
		assertTrue(Gen.operator(module, "Lamp_put").startsWith("Lamp_put(self, p__x, p__a) == (self \\in Lamp) /\\ (p__x \\in {FALSE, TRUE, Undef})"
				+ " /\\ (p__a \\in {FALSE, TRUE, Undef}) /\\ "), Gen.operator(module, "Lamp_put"));
		assertTrue(module.contains("\\E p__x \\in {FALSE, TRUE, Undef} : \\E p__a \\in {FALSE, TRUE, Undef} : Lamp_put(self, p__x, p__a))"), module);
		assertEquals(0, Gen.sany(spec).exit(), Gen.sany(spec).output());
	}

	/** An argument that can be Undef is read as USE reads null: the assignment of the body is guarded. */
	@Test
	void C15_aBodyThatReadsAnArgumentWithAnUndefinedValueGuardsTheAssignmentOnIt() {
		GeneratedSpec spec = spec(Env.resource("models/u18a-undef-read.use"));
		String module = Gen.module(spec);
		String operator = Gen.operator(module, "Lamp_put");
		assertTrue(java.util.regex.Pattern.compile("\\(IF \\(*p__x\\)* = Undef\\)* THEN Undef ELSE").matcher(operator).find(), operator);
		assertTrue(operator.startsWith("Lamp_put(self, p__x) == (self \\in Lamp) /\\ (p__x \\in {FALSE, TRUE, Undef}) /\\ "), operator);
		assertEquals(0, Gen.sany(spec).exit(), Gen.sany(spec).output());
	}

	/** An operand that is an atom is printed where it is used, with no binding: the text does not change. */
	@Test
	void C8_anExpressionOverAtomsKeepsItsText() {
		String module = Gen.module(spec("""
				@tla(invariants="every-state")
				model Atoms
				@tla(objects="1", step="new")
				class C
				attributes
				  n : Integer init: 0
				operations
				  @tla(step="call")
				  inc()
				  begin
				    self.n := self.n + 1
				  end
				  pre below: self.n < 2
				end
				constraints
				context C inv positive: self.n > 0
				"""));
		assertEquals(
				"C_inc == \\E self \\in C : ((((IF ((C_n[self]) = Undef) THEN Undef ELSE (C_n[self] < 2))) = TRUE) /\\ "
						+ "LET C_n_1 == [C_n EXCEPT ![self] = (IF ((C_n[self]) = Undef) THEN Undef ELSE (C_n[self] + 1))] IN ((C_n' = C_n_1) /\\ (UNCHANGED <<C>>)))",
				Gen.operator(module, "C_inc"));
		assertEquals("positive == \\A self \\in C : (((IF ((C_n[self]) = Undef) THEN Undef ELSE (C_n[self] > 0))) = TRUE)",
				Gen.operator(module, "positive"));
	}

	@Test
	void C7_aStepWithoutParameterKeepsItsNullaryOperatorNamedInNext() {
		GeneratedSpec spec = spec(Steps.withOp(Steps.stepOp("tick", "self.n := self.n + 1")));
		String module = Gen.module(spec);
		assertTrue(Gen.operator(module, "C_tick").startsWith("C_tick == \\E self \\in C : ("), Gen.operator(module, "C_tick"));
		String next = Gen.operator(module, "Next");
		assertTrue(next.contains("C_tick") && !next.contains("C_tick("), next);
		assertEquals("C::tick", spec.sources().get("C_tick").toString());
	}

	@Test
	void C8_anIntegerParameterWithParamSettingIsAStepOperatorToo() {
		GeneratedSpec spec = spec(Env.resource("models/step-param.use"));
		String module = Gen.module(spec);
		assertTrue(Gen.operator(module, "C_add").startsWith("C_add(self, p__p) == (self \\in C) /\\ (p__p \\in {1, 2}) /\\ "),
				Gen.operator(module, "C_add"));
		assertTrue(module.contains("(\\E self \\in {C_Pool[i] : i \\in 1..Len(C_Pool)} : \\E p__p \\in {1, 2} : C_add(self, p__p))"), module);
	}

	/** The four characters a, backslash, t, b are one TLA+ string that reads the same four characters. */
	@Test
	void C16_aBackslashInAStringLiteralIsDoubled() {
		String module = Gen.module(spec(Steps.withOp(Steps.stepOp("tick", "if 'a\\\\tb' = '' then self.n := self.n + 1 end"))));
		assertTrue(module.contains("\"a\\\\tb\""), module);
	}
}
