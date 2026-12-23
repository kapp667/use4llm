package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.tzi.use.tla.support.CModel;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Judged;
import org.tzi.use.tla.support.PModel;

/**
 * A name that the plugin makes never meets a name of the model. Each claim runs USE's own check or steps on a model whose
 * names are close to generated ones, then {@code tla -check} on the same model, and compares what the two report.
 */
class GeneratedNamesTest {
	private static final String LOCAL = "declare v : Integer; ";

	/** USE's last {@code step q} waits at this condition, its invariant holds, and the plugin finds the deadlock. */
	private static void assertDeadlockWhereUseBlocks(Judged run, String blocked, int steps) {
		assertEquals(1, run.run().matching(blocked).size(), "USE waits\n" + run.run().transcript());
		assertEquals(List.of(), Judged.rejected(run.run()), "USE's check\n" + run.run().transcript());
		run.assertStops("Error: tla: DEADLOCK after " + steps + " steps", 11);
	}

	/** The attribute or invariant has a name that no TLA+ module can declare. */
	private static void assertNameReserved(CModel model, String element, String name) {
		Judged run = model.judged();
		assertEquals(List.of(), Judged.rejected(run.run()), "USE's check\n" + run.run().transcript());
		run.assertStops("Error: tla: NAME_RESERVED " + element + ": " + element + " has the reserved name " + name + " is not supported.", 4);
	}

	@Test
	void N1_aLabelNamedDoneIsNotTheEndOfTheProcess() {
		Judged run = PModel.of("label A: self.z := 1; label Done: await self.z = 5; self.y := 1").stepped(2);
		assertDeadlockWhereUseBlocks(run, "Process q blocked at await (self.z = 5).", 1);
	}

	@Test
	void N2_aProcessWithALabelNamedDoneEnds() {
		PModel.of("label A: self.z := 1; label Done: self.y := self.y + 1").withInvariant("self.y < 2").stepped(2).assertPassAsInUse();
	}

	@Test
	void N3_aLabelNamedAsTheLabelOfAnAwaitDoesNotSkipTheAwait() {
		CModel model = CModel.of("self.x < 2")
				.withCalledBody("label await_1: self.x := self.x + 1; await self.x = 5; self.x := self.x + 1");
		Judged run = Judged.of(model.text(), CModel.after("!p.bump()", "? p.x"));
		assertEquals(1, run.run().matching("Call 1 !p.bump() blocked at await (self.x = 5).").size(), "USE waits\n" + run.run().transcript());
		assertEquals(List.of("-> 1 : Integer"), run.run().matching("-> "), run.run().transcript());
		run.assertStops("Error: tla: DEADLOCK after 2 steps", 11);
	}

	@Test
	void N4_aLabelNamedIdleIsNotTheStateOfAnIdleCall() {
		CModel.of("self.x < 3").withCalledBody("self.x := self.x + 1; label Idle: self.x := self.x + 1").bumped().assertPassAsInUse();
	}

	@Test
	void N5_labelsNamedNextAndPcPass() {
		PModel.of("label next: self.z := 1; label pc: self.y := 1").stepped(2).assertPassAsInUse();
	}

	@Test
	void N6_aLabelNamedAsALocalPasses() {
		PModel.of(LOCAL + "label A: v := 1; label v: self.y := v").stepped(2).assertPassAsInUse();
	}

	/** A process with a label L that calls a procedure with a label L. */
	private static Judged sameLabelTwice(String invariant) {
		return PModel.of("label A: self.go(); label L: self.y := self.y + 1")
				.withOperations("""
						  go()
						  begin
						    label L: self.y := self.y + 3
						  end
						""")
				.withInvariant(invariant)
				.stepped(3);
	}

	@Test
	void N7_theSameLabelInAProcessAndItsProcedureFindsTheViolation() {
		sameLabelTwice("self.y < 4").assertViolatedAsInUse(3);
	}

	@Test
	void N8_theSameLabelInAProcessAndItsProcedurePasses() {
		sameLabelTwice("self.y < 5").assertPassAsInUse();
	}

	@Test
	void N9_theArgumentOfAProcedureWithAPreconditionKeepsItsValue() {
		PModel.of("label A: self.go((self.y + 1) * 2); label B: self.y := 1")
				.withOperations("""
						  go(a : Integer)
						  begin
						    label G: self.y := a
						  end
						    pre two: a = 2
						""")
				.withInvariant("self.y < 2")
				.stepped(2)
				.assertViolatedAsInUse(2);
	}

	@Test
	void N10_aVariableThatShadowsAVariableOfTheSameNamePasses() {
		CModel.of("let v : Integer = 1 in (let v : Integer = v + 1 in v = 2)").bumped().assertPassAsInUse();
		CModel.of("Set{1, 2}->exists(e | Set{3}->forAll(e | e = 3) and e = 2)").bumped().assertPassAsInUse();
		Judged.of(PModel.of("label A: with v in Set{1, 2} do with v in Set{v} do self.y := v end end").text(),
				"!new P('q')", "check", "step q 1 1", "check").assertPassAsInUse();
	}

	@Test
	void N11_implicitIteratorVariablesPass() {
		CModel.of("C.allInstances()->select(x >= 0)->size() = 2 and C.allInstances().x->asSet()->includes(self.x)")
				.judged()
				.assertPassAsInUse();
	}

	@Test
	void N12_aConstantNamedAsAVariableOfThePreludePasses() {
		CModel model = CModel.of("self.x < a and (self.b or true)").withHead("constants a : Integer");
		Judged.of(model.text(), "constants a = 3", "!new C('p')", "!p.setup()", "check", "!p.bump()", "check").assertPassAsInUse();
	}

	@Test
	void N13_aTupleFieldNamedAsAKeywordOrAnUnderscorePasses() {
		CModel.of("Tuple{IF = 1, _ = 2}.IF = 1").judged().assertPassAsInUse();
	}

	@Test
	void N14_attributesNamedAsTheFrameVariablesOfAProcessPass() {
		PModel.of(LOCAL + "label A: v := 1; label B: self.y := v")
				.withAttributes("""
						  run_v : Integer init: 5
						  run_pc : Integer init: 6
						""")
				.withInvariant("self.y < 2 and self.run_v = 5 and self.run_pc = 6")
				.stepped(2)
				.assertPassAsInUse();
	}

	@Test
	void N15_anAttributeWithADollarIsRefusedByName() {
		assertNameReserved(CModel.of("self.x < 5").withAttributes("  $v : Integer"), "C::$v", "C_$v");
	}

	@Test
	void N16_anInvariantNamedAsAFairnessOperatorIsRefusedByName() {
		assertNameReserved(CModel.of("true").withConstraints("context C inv WF_a: self.x < 5"), "C::WF_a", "WF_a");
	}

	@Test
	void N17_classesNamedAbsAndRefinesDoNotHideTheRefinementViolation() {
		String model = Env.resource("models/u9c-wrong.use").replaceAll("\\bCounter\\b", "Abs").replaceAll("\\bInc\\b", "Refines");
		Judged run = Judged.of(model, "!create w : World", "!w.setup()", "step Refines1");
		assertEquals(1, run.run().matching("Error: Step of Refines1 does not refine atomic").size(),
				"USE refuses the step\n" + run.run().transcript());
		run.assertStops("Error: tla: PROPERTY_VIOLATED Refines after 1 steps", 13);
	}
}
