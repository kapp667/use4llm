package org.tzi.use.tla.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tzi.use.tla.support.Steps.code;
import static org.tzi.use.tla.support.Steps.stepOp;
import static org.tzi.use.tla.support.Steps.withOp;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.harness.IrRewrite;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Gen;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;

/** Claims C1 to C10 and E1 to E16 of lot B: the plan and the emitted module and cfg, through TlaGenerator and CoreTestPort. */
class StepsCoreTest {
	private static final String CLASS_C = "@tla(objects=\"1\", step=\"new\")\nclass C\nattributes\n  n : Integer init: 0\n";

	private static LoweredModel constProbe() {
		return Gen.lowered(Models.compile(Env.model("b/probe-constants.use")), Steps.constProbe(3, 1, 2));
	}

	private static List<String> cfgLines(GeneratedSpec spec) {
		return Arrays.stream(spec.cfg().split("\n")).map(String::trim).toList();
	}

	private static GeneratedSpec emitted(LoweredModel lowered) {
		return CoreTestPort.emit(Out.ok(CoreTestPort.plan(lowered, Set.of())));
	}

	private static List<Refusal> planRefusals(String useText) {
		LoweredModel lowered = Out.ok(Steps.read(useText));
		return Out.refusals(CoreTestPort.plan(lowered, Set.of()));
	}

	// ---- C: the plan ----

	@Test
	void C1_theProbeConstantsPlanChecksListedAndKeepsDeadlockOffForSettingsSteps() {
		GeneratedSpec spec = emitted(constProbe());
		assertEquals(List.of("INVARIANT Listed"), cfgLines(spec).stream().filter(l -> l.startsWith("INVARIANT")).toList());
		assertTrue(cfgLines(spec).contains("CHECK_DEADLOCK FALSE"), spec.cfg());
	}

	@Test
	void C2_aGivenCheckDeadlockTrueIsKept() {
		String text = "@tla(checkDeadlock=\"true\")\n" + withOp(stepOp("tick", "self.n := 1"));
		GeneratedSpec spec = emitted(Out.ok(Steps.read(text)));
		assertTrue(cfgLines(spec).contains("CHECK_DEADLOCK TRUE"), spec.cfg());
	}

	@Test
	void C3_theInitModelChecksTheMultiplicityOfTheAssociationThenItsInvariant() {
		GeneratedSpec spec = emitted(Out.ok(Steps.readFile("b/e3-init.use")));
		List<String> invariants = cfgLines(spec).stream().filter(l -> l.startsWith("INVARIANT")).toList();
		assertEquals(List.of("INVARIANT Holds_holder_mult", "INVARIANT notNegative"), invariants);
	}

	@Test
	void C4_anAttributeNamedInitIsRefusedAsReserved() {
		List<Refusal> all = planRefusals("model M\n" + CLASS_C + "  Init : Integer init: 0\nend\n");
		assertTrue(all.stream().anyMatch(r -> r.code() == code("NAME_RESERVED") && r.site().element().equals("C::Init")), all.toString());
	}

	@Test
	void C5_twoElementsThatMapToOneIdentifierAreRefusedNamingBoth() {
		String text = "model M\n@tla(objects=\"1\")\nclass A_b\nend\n@tla(objects=\"1\")\nclass A\nattributes\n  b : Integer init: 0\nend\n";
		List<Refusal> all = planRefusals(text);
		Refusal clash = all.stream().filter(r -> r.code() == code("NAME_CLASH")).findFirst().orElseThrow(() -> new AssertionError(all.toString()));
		assertTrue(clash.message().contains("A_b") && clash.message().contains("A::b"), clash.message());
	}

	@Test
	void C6_anAttributeNamedPcIsAccepted() {
		Out.ok(CoreTestPort.plan(Out.ok(Steps.read("model M\n" + CLASS_C + "  pc : Integer init: 0\nend\n")), Set.of()));
	}

	@Test
	void C7_aModelNamedIntegersIsRefusedAsAReservedModuleName() {
		LoweredModel lowered = Out.ok(Steps.read("model Integers\n" + CLASS_C + "end\n"));
		Outcome<GeneratedSpec> out = Gen.generate(lowered);
		assertTrue(out instanceof Refused<GeneratedSpec> r && r.refusals().toList().stream().anyMatch(x -> x.code() == RefusalCode.MODULE_NAME_RESERVED), out.toString());
	}

	static Stream<Arguments> unplannedSettings() {
		String cls = "class C\nattributes\n  n : Integer init: 0\noperations\n  q() : Boolean = self.n > 0\nend\n";
		return Stream.of(
				Arguments.of("view", "@tla(view=\"C::q\")\nmodel M\n@tla(objects=\"1\", step=\"new\")\n" + cls),
				Arguments.of("actionConstraint", "@tla(actionConstraint=\"C::q\")\nmodel M\n@tla(objects=\"1\", step=\"new\")\n" + cls),
				Arguments.of("symmetry", "model M\n@tla(objects=\"2\", symmetry=\"true\", step=\"new\")\n" + cls),
				Arguments.of("bound_Integer", "@tla(bound_Integer=\"0..9\")\nmodel M\n@tla(objects=\"1\", step=\"new\")\n" + cls),
				Arguments.of("property=infinitelyOften", "model M\n@tla(objects=\"1\", step=\"new\")\nclass C\nattributes\n  n : Integer init: 0\noperations\n"
						+ "  @tla(property=\"infinitelyOften\")\n  q() : Boolean = self.n > 0\nend\n"),
				Arguments.of("at", "model M\n@tla(objects=\"1\", step=\"new\")\nclass C\nattributes\n  n : Integer init: 0\nend\nconstraints\ncontext C\n  @tla(at=\"quiescent\")\n  inv i: self.n >= 0\n"));
	}

	@ParameterizedTest(name = "C8 {0}")
	@MethodSource("unplannedSettings")
	void C8_aSettingOfALaterUnitIsRefusedNamingTheSetting(String setting, String text) {
		List<Refusal> all = planRefusals(text);
		assertTrue(all.stream().anyMatch(r -> r.code() == RefusalCode.UNKNOWN_MODEL_ELEMENT
				&& (r.site().element().contains(setting) || r.message().contains(setting))), all.toString());
	}

	@ParameterizedTest(name = "C9 {0}")
	@MethodSource("generated")
	void C9_emitOfPlanEqualsGenerate(String name, LoweredModel lowered) {
		assertEquals(Out.ok(Gen.generate(lowered)), emitted(lowered));
	}

	static Stream<Arguments> generated() {
		return Stream.of(Arguments.of("L1", constProbe()), Arguments.of("L3", copyLowered()),
				Arguments.of("L6", Out.ok(Steps.readFile("b/u3a-assert-holds.use"))), Arguments.of("L8", Out.ok(Steps.readFile("b/e3-init.use"))));
	}

	private static LoweredModel copyLowered() {
		return Out.ok(Steps.read(Models.compile(Env.resource("models/probe-soil-steps.use")), new NoConstants(), Set.of()));
	}

	@Test
	void C10_withModelReplacesTheModelAndKeepsThePlan() {
		LoweredModel three = constProbe();
		LoweredModel two = Gen.lowered(Models.compile(Env.model("b/probe-constants.use")), Steps.constProbe(2, 1, 2));
		Program program = Out.ok(CoreTestPort.plan(three, Set.of()));
		GeneratedSpec changed = CoreTestPort.emit(CoreTestPort.withModel(program, two.model()));
		assertTrue(cfgLines(changed).contains("N = 2"), changed.cfg());
		assertEquals(cfgLines(CoreTestPort.emit(program)).stream().filter(l -> l.startsWith("INVARIANT") || l.startsWith("CHECK_DEADLOCK")).toList(),
				cfgLines(changed).stream().filter(l -> l.startsWith("INVARIANT") || l.startsWith("CHECK_DEADLOCK")).toList());
	}

	@Test
	void V13_aVariableWithNoDeclarationInScopeIsAnInternalErrorThatNamesIt() {
		LoweredModel lowered = Out.ok(Steps.read("model M\n" + CLASS_C + "end\nconstraints\ncontext C inv ok: self.n >= 0\n"));
		Ir.Model unbound = (Ir.Model) IrRewrite.rewrite(lowered.model(), node -> node instanceof Ir.Holds ? new Ir.Holds(new Ir.VarRead("zz")) : node);
		assertNotEquals(lowered.model(), unbound, "the invariant now reads zz");
		PluginError error = assertThrows(PluginError.class, () -> emitted(new LoweredModel(unbound, lowered.settings(), lowered.slice())));
		assertTrue(error.getMessage().contains("zz"), error.getMessage());
	}

	// ---- E: the emitted text ----

	@Test
	void E1_constantsAndTheirCfgValues() {
		GeneratedSpec spec = Out.ok(Gen.generate(constProbe()));
		assertTrue(Gen.module(spec).contains("CONSTANTS Undef, Counter_1, N, K"), Gen.module(spec));
		for (String line : List.of("N = 3", "K = {1, 2}", "Counter_1 = Counter_1", "Undef = Undef", "CHECK_DEADLOCK FALSE")) {
			assertTrue(cfgLines(spec).contains(line), line + " in\n" + spec.cfg());
		}
		assertEquals(0, Gen.sany(spec).exit(), Gen.sany(spec).output());
	}

	@Test
	void E2_everyAssumeIsDefinedByName() {
		String module = Gen.module(Out.ok(Gen.generate(constProbe())));
		assertTrue(module.contains("ASSUME Positive == ") && module.contains("ASSUME InRange == "), module);
	}

	@Test
	void E3_theCallStepRangesOverTheLiveObjectsWithItsPreconditionAsATruthTest() {
		String op = Gen.operator(Gen.module(Out.ok(Gen.generate(constProbe()))), "Counter_tick");
		assertTrue(op.startsWith("Counter_tick == \\E self \\in Counter : "), op);
		assertTrue(op.contains(" = TRUE)"), op);
	}

	@Test
	void E4_theTickStepLeavesTheObjectSetUnchanged() {
		String op = Gen.operator(Gen.module(Out.ok(Gen.generate(constProbe()))), "Counter_tick");
		assertTrue(op.contains("(UNCHANGED <<Counter>>)"), op);
	}

	@ParameterizedTest(name = "E5 {0}")
	@org.junit.jupiter.params.provider.ValueSource(strings = {"op_assign", "op_if_else", "op_empty_statement"})
	void E5_aCallStepNamesEveryStateVariableItDoesNotWriteInUnchanged(String op) {
		String text = Gen.operator(Gen.module(Gen.copy()), "C_" + op);
		java.util.regex.Matcher m = Pattern.compile("UNCHANGED <<([^>]*)>>").matcher(text);
		assertTrue(m.find(), text);
		List<String> unchanged = Arrays.stream(m.group(1).split(",")).map(String::trim).toList();
		assertTrue(unchanged.containsAll(List.of("C", "C_b", "C_str", "C_q", "C_st", "D", "CD")), unchanged.toString());
		assertFalse(unchanged.contains("C_n"), "C_n is written: " + unchanged);
	}

	@Test
	void E6_anIfElseTestsTheConditionAndWritesTheAttributeInBothBranches() {
		String op = Gen.operator(Gen.module(Gen.copy()), "C_op_if_else");
		assertTrue(op.contains("IF ((C_b[self]) = TRUE) THEN"), op);
		assertTrue(op.split(Pattern.quote("C_n' = "), -1).length - 1 >= 2, "C_n' is primed in both branches: " + op);
	}

	@Test
	void E7_anAssertFailsWithTheOperationAndTheMessage() {
		String module = Gen.module(Gen.handover("b/u3a-assert-holds.use"));
		assertTrue(module.contains("Assert("), module);
		assertTrue(module.contains("Counter::tick: assertion 'n stays below the limit' failed"), module);
	}

	@Test
	void E8_theInitialStateOfTheInitModelIsOneStateWithItsLink() {
		String init = Gen.operator(Gen.module(Gen.handover("b/e3-init.use")), "Init");
		assertTrue(init.contains("Holds = {<<Person_1, Account_1>>}"), init);
		assertFalse(init.contains("\\E"), init);
	}

	@Test
	void E9_theMultiplicityCheckIsDefinedAndListedInTheCfg() {
		GeneratedSpec spec = Gen.handover("b/e3-init.use");
		assertTrue(Gen.module(spec).contains("Holds_holder_mult"), Gen.module(spec));
		assertTrue(cfgLines(spec).contains("INVARIANT Holds_holder_mult"), spec.cfg());
	}

	static Stream<Arguments> everyModel() {
		return Stream.of(Arguments.of("probe-constants", Out.ok(Gen.generate(constProbe()))), Arguments.of("steps", Gen.copy()),
				Arguments.of("e3-init", Gen.handover("b/e3-init.use")), Arguments.of("assert", Gen.handover("b/u3a-assert-holds.use")));
	}

	@ParameterizedTest(name = "E10 E11 E12 {0}")
	@MethodSource("everyModel")
	void E10_E11_E12_theModuleShapeHolds(String name, GeneratedSpec spec) {
		String module = Gen.module(spec);
		assertTrue(module.contains("EXTENDS Integers, Sequences, FiniteSets, TLC"), module);
		for (String op : List.of("FirstFree\\(pool, alive\\)", "UOr\\(a, b\\)", "UAnd\\(a, b\\)", "UNot\\(a\\)")) {
			assertEquals(1, Pattern.compile("(?m)^" + op + "\\s+==").matcher(module).results().count(), op);
		}
		assertFalse(Pattern.compile("(?m)^\\s*(/\\\\|\\\\/)").matcher(module).find(), "no bulleted conjunction list");
		String[] lines = module.split("\n");
		assertTrue(lines[0].startsWith("---- MODULE "), lines[0]);
		assertTrue(lines[1].matches("\\\\\\* generated by the USE TLA\\+ plugin; model \\w+; digest [0-9a-f]{64}"), lines[1]);
		assertEquals(0, Gen.sany(spec).exit(), Gen.sany(spec).output());
	}

	@Test
	void E13_arithmeticOnTwoLiteralsHasNoUndefinedGuard() {
		String op = Gen.operator(Gen.module(Gen.spec(withOp(stepOp("op_sum", "self.n := 1 + 2")))), "C_op_sum");
		assertTrue(op.contains("(1 + 2)"), op);
		assertFalse(op.contains("IF"), op);
	}

	@Test
	void E14_anEqualityOfAnAttributeAndALiteralHasNoUndefinedGuard() {
		String op = Gen.operator(Gen.module(Gen.spec(withOp(stepOp("op_eq", "if self.n = 1 then self.b := true else self.b := false end")))), "C_op_eq");
		assertTrue(op.contains("(C_n[self] = 1)"), op);
		assertFalse(op.contains("(C_n[self] = Undef)"), op);
	}

	@Test
	void E15_aDisjunctionUsesTheThreeValuedOperator() {
		String op = Gen.operator(Gen.module(Gen.spec(withOp(stepOp("op_or", "if self.b or self.n = 1 then self.n := 2 end")))), "C_op_or");
		assertTrue(op.contains("UOr("), op);
	}

	@Test
	void E16_aCreateInABodyFailsWithAnAssertWhenThePoolIsFull() {
		String op = Gen.operator(Gen.module(Gen.spec(withOp(stepOp("op_new", "declare d : D; d := new D")))), "C_op_new");
		assertTrue(op.contains("Assert("), op);
		assertTrue(op.contains("the pool of D (objects=2) is full"), op);
	}
}
