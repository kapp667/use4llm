package org.tzi.use.tla.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tzi.use.tla.support.Steps.code;
import static org.tzi.use.tla.support.Steps.find;
import static org.tzi.use.tla.support.Steps.stepOp;
import static org.tzi.use.tla.support.Steps.withOp;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.tzi.use.tla.api.ElementStatus;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.OmitReason;
import org.tzi.use.tla.api.Omitted;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SliceEntry;
import org.tzi.use.tla.api.Translated;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;
import org.tzi.use.uml.mm.MClassInvariant;

/** Claims R1 to R33 of lot A: each construct that U3 does not lower is refused with its code and the element. */
class StepsRefusalTest {
	private static final String C0 = "class C\nattributes\n  n : Integer init: 0\n";
	private static final String ONE = "@tla(objects=\"1\", step=\"new\")\n";

	private static Arguments row(String id, String text, String code, String element) {
		return Arguments.of(id, text, code, element);
	}

	static Stream<Arguments> refusals() {
		return Stream.of(
				row("R2", "model M\ndataType Pair\nend\n", "DATA_TYPE", "Pair"),
				row("R3", "model M\nsignal Ping\nend\n", "SIGNAL", "Ping"),
				row("R4", "model M\nenum Color { red, green }\n", "ENUM_TYPE", "Color"),
				row("R5", "model M\nclass A\nend\nclass B < A\nend\n", "GENERALIZATION", "B"),
				row("R6", "model M\nabstract class A\nend\n", "ABSTRACT_CLASS", "A"),
				row("R7", "model M\nclass A\nstatemachines\npsm Life\nstates\n  s : initial\n  t\ntransitions\n  s -> t\nend\nend\n",
						"STATE_MACHINE", "A"),
				row("R8", "model M\nclass A\nattributes\n  n : Integer init: 0\n  d : Integer derive: self.n + 1\nend\n", "DERIVED_ATTRIBUTE", "A::d"),
				row("R9", "model M\nclass A\nattributes\n  r : Real\nend\n", "REAL_TYPE", "A::r"),
				row("R10", "model M\nclass A\nattributes\n  o : OrderedSet(Integer)\nend\n", "UNKNOWN_TYPE", "A::o"),
				row("R11", "model M\nclass A\nattributes\n  m : Integer\n  n : Integer init: self.m + 1\nend\n", "INIT_READS_STATE", "A::n"),
				row("R13", "model M\nclass A\nend\nclass B\nend\nassociationclass AC between\n  A[*]\n  B[*]\nend\n", "ASSOCIATION_CLASS", "AC"),
				row("R14", "model M\nclass A\nend\nclass B\nend\nclass E\nend\nassociation T between\n  A[*]\n  B[*]\n  E[*]\nend\n",
						"NARY_ASSOCIATION", "T"),
				row("R15", "model M\nclass A\nend\nclass B\nend\nassociation Q between\n  A[*] role as qualifier (k : Integer)\n  B[*] role bs\nend\n",
						"QUALIFIER", "Q"),
				row("R16", "model M\nclass A\nend\nclass B\nend\nassociation O between\n  A[*] role as\n  B[*] role bs ordered\nend\n",
						"ORDERED_END", "O"),
				row("R17", "model M\nclass A\nend\nclass B\nend\ncomposition P between\n  A[1] role whole\n  B[*] role parts\nend\n",
						"AGGREGATION", "P"),
				row("R18", "model M\nclass A\nend\nclass B\nend\nassociation X between\n  A[*] role as\n  B[*] role bs\nend\n"
						+ "association Y between\n  A[*] role ys\n  B[*] role zs derived = self.bs\nend\n", "DERIVED_END", "Y"),
				row("R19", "model M\nclass A\nend\nclass B\nend\nassociation X between\n  A[*] role as\n  B[*] role bs\nend\n"
						+ "association Y between\n  A[*] role ys\n  B[*] role zs subsets bs\nend\n", "END_CONSTRAINT", "Y"),
				row("R20", "model M\n" + ONE + C0 + "operations\n  @tla(step=\"call\")\n  op()\n  begin\n    self.n := 1\n  end\n"
						+ "  post p: self.n = 1\nend\n", "POSTCONDITION", "C::op"),
				row("R21b", "model M\n" + ONE + C0 + "end\nconstraints\ncontext C existential inv e: self.n = 0\n", "EXISTENTIAL_INVARIANT", "C::e"),
				row("R25", withOp(stepOp("op_print", "WriteLine('x')")), "OUTPUT_STATEMENT", "C::op_print"),
				row("R26", withOp(stepOp("op_while_unlabelled", "while self.n < 2 do self.n := self.n + 1 end")),
						"UNLABELLED_WHILE", "C::op_while_unlabelled"),
				row("R27", withOp(stepOp("op_for", "for x in self.q do self.n := self.n + x end")), "FOR_LOOP", "C::op_for"),
				row("R28", withOp(stepOp("op_nested", "if self.b then begin self.n := 1 end end")), "NESTED_BLOCK", "C::op_nested"),
				row("R29", withOp(stepOp("op_destroy", "declare d : D; d := new D; destroy d")), "UNKNOWN_STATEMENT", "C::op_destroy"),
				row("R30", withOp(stepOp("op_iterate", "self.n := self.q->iterate(x; acc : Integer = 0 | acc + x)")),
						"UNKNOWN_EXPRESSION", "C::op_iterate"),
				row("R31", withOp(stepOp("op_abs", "self.n := self.n.abs()")), "UNKNOWN_OPERATION", "C::op_abs"));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("refusals")
	void eachConstructIsRemovedFromTheSliceWithItsCodeAndElement(String id, String text, String codeName, String element) {
		Outcome<LoweredModel> outcome = Steps.read(text.replaceFirst("model M\n", "model M\n" + KEPT_CLASS));
		if (OMITTED.contains(id)) {
			assertEquals(new Omitted(id.equals("R21b") ? OmitReason.NOT_CHECKED : OmitReason.DEAD_DECLARATION), statusOf(outcome, element), id + " on " + element);
			return;
		}
		Refusal found = find(outcome, code(codeName), element);
		assertNotNull(found, id + ": expected " + codeName + " on " + element + ", got " + outcome);
	}

	/** One class that the slice keeps, so that the construct under test never empties the slice. */
	private static final String KEPT_CLASS = "@tla(objects=\"1\", step=\"new\")\nclass K\nattributes\n  k : Integer init: 0\nend\n";
	/** The codes whose element the slice only omits: a dead declaration, or an invariant that is not checked. */
	private static final Set<String> OMITTED = Set.of("R2", "R3", "R4", "R21b");

	private static ElementStatus statusOf(Outcome<LoweredModel> outcome, String element) {
		return Out.ok(outcome).slice().entries().stream().filter(e -> e.element().toString().equals(element)).map(SliceEntry::status).findFirst()
				.orElseThrow(() -> new AssertionError(element + " has no entry in " + outcome));
	}

	@Test
	void R1_anImportedModelIsRefused(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws java.io.IOException {
		java.nio.file.Files.writeString(dir.resolve("Dates.use"), "model Dates\n\nclass Day\nend\n");
		java.nio.file.Path main = dir.resolve("Main.use");
		java.nio.file.Files.writeString(main, "import { Day } from \"" + dir.resolve("Dates.use") + "\"\n\nmodel Main\n\n" + ONE + C0 + "end\n");
		var err = new java.io.PrintWriter(new java.io.StringWriter());
		try (var in = java.nio.file.Files.newInputStream(main)) {
			var model = org.tzi.use.parser.use.USECompiler.compileSpecification(in, main.toString(), main.toUri(), err,
					new org.tzi.use.uml.mm.ModelFactory());
			assertNotNull(model, "the import model must compile");
			Outcome<LoweredModel> outcome = Steps.read(model, new NoConstants(), Set.of());
			assertTrue(Out.refusals(outcome).stream().anyMatch(r -> r.code() == code("IMPORTED_MODEL")), outcome.toString());
		}
	}

	@Test
	void R1_constantsThatComeInWithAnImportNeedValuesFirst(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws java.io.IOException {
		java.nio.file.Files.writeString(dir.resolve("Dates.use"),
				"model Dates\nconstants\n  K : Integer\nclass Day\nattributes\n  k : Integer init: K\nend\n");
		java.nio.file.Path main = dir.resolve("Main.use");
		java.nio.file.Files.writeString(main, "import { Day } from \"" + dir.resolve("Dates.use") + "\"\n\nmodel Main\n\n" + ONE + C0 + "end\n");
		var err = new java.io.PrintWriter(new java.io.StringWriter());
		try (var in = java.nio.file.Files.newInputStream(main)) {
			var model = org.tzi.use.parser.use.USECompiler.compileSpecification(in, main.toString(), main.toUri(), err,
					new org.tzi.use.uml.mm.ModelFactory());
			assertNotNull(model, "the import model must compile");
			Refusal first = Out.onlyRefusal(ReadTestPort.read(java.util.Optional.of(model), new NoConstants(), Set.of()));
			assertEquals(code("CONSTANTS_UNSET"), first.code(), first.toString());
			assertEquals("Main", first.site().element());
			assertEquals("constants without values: K. Set them with the constants command first", first.message());
		}
	}

	@Test
	void R12_anInitThatReadsNothingIsAcceptedBesideOneThatReadsState() {
		String text = "model M\n" + ONE + "class C\nattributes\n  m : Integer init: 0\n  n : Integer init: self.m\nend\n";
		Outcome<LoweredModel> out = Steps.read(text);
		assertNotNull(find(out, code("INIT_READS_STATE"), "C::n"));
		assertEquals(null, find(out, code("INIT_READS_STATE"), "C::m"));
		assertEquals(new Translated(), statusOf(out, "C::m"));
	}

	@Test
	void R21_anInactiveInvariantIsOmittedAsNotChecked() {
		var model = Models.compile("model M\n" + ONE + C0 + "end\nconstraints\ncontext C inv i: self.n >= 0\n");
		invariant(model, "i").setActive(false);
		assertEquals(new Omitted(OmitReason.NOT_CHECKED), statusOf(Steps.read(model, new NoConstants(), Set.of()), "C::i"));
	}

	@Test
	void R22_aNegatedInvariantIsOmittedAsNotChecked() {
		var model = Models.compile("model M\n" + ONE + C0 + "end\nconstraints\ncontext C inv i: self.n >= 0\n");
		invariant(model, "i").setNegated(true);
		assertEquals(new Omitted(OmitReason.NOT_CHECKED), statusOf(Steps.read(model, new NoConstants(), Set.of()), "C::i"));
	}

	@Test
	void R21_anActiveInvariantIsNotRefused() {
		var model = Models.compile("model M\n" + ONE + C0 + "end\nconstraints\ncontext C inv i: self.n >= 0\n");
		Out.ok(Steps.read(model, new NoConstants(), Set.of()));
	}

	@Test
	void R29_theMessageNamesTheStatementClass() {
		Refusal r = find(Steps.read(withOp(stepOp("op_destroy", "declare d : D; d := new D; destroy d"))),
				code("UNKNOWN_STATEMENT"), "C::op_destroy");
		assertNotNull(r);
		assertTrue(r.message().contains("MObjectDestructionStatement"), r.message());
	}

	@Test
	void R30_theMessageNamesTheExpressionClass() {
		Refusal r = find(Steps.read(withOp(stepOp("op_iterate", "self.n := self.q->iterate(x; acc : Integer = 0 | acc + x)"))),
				code("UNKNOWN_EXPRESSION"), "C::op_iterate");
		assertNotNull(r);
		assertTrue(r.message().contains("ExpIterate"), r.message());
	}

	@Test
	void R31_theMessageNamesTheOperation() {
		Refusal r = find(Steps.read(withOp(stepOp("op_abs", "self.n := self.n.abs()"))), code("UNKNOWN_OPERATION"), "C::op_abs");
		assertNotNull(r);
		assertTrue(r.message().contains("abs"), r.message());
	}

	/** The refinement of a lowered model as attribute to value, read by name so that the test compiles before the model holds one. */
	private static Map<String, Object> loweredRefinement(LoweredModel lowered) throws ReflectiveOperationException {
		Object model = lowered.model();
		Optional<?> refinement = (Optional<?>) model.getClass().getMethod("refinement").invoke(model);
		Object present = refinement.orElseThrow(() -> new AssertionError("the lowered model holds no refinement"));
		Map<String, Object> maps = new LinkedHashMap<>();
		for (Object mapped : (List<?>) present.getClass().getMethod("maps").invoke(present)) {
			maps.put(String.valueOf(mapped.getClass().getMethod("attr").invoke(mapped)), mapped.getClass().getMethod("value").invoke(mapped));
		}
		return maps;
	}

	@Test
	void R33_aRefinesClauseIsLoweredAndThePlanRefusesTheCreationStepUnderIt() throws ReflectiveOperationException {
		var model = Models.compile("model M\n" + ONE + C0 + "end\n");
		model.setRefinement(Map.of(model.getClass("C").attribute("n", false), new org.tzi.use.uml.ocl.expr.ExpConstInteger(1)));
		LoweredModel lowered = Out.ok(Steps.read(model, new NoConstants(), Set.of()));
		assertEquals(Map.of("C::n", new Ir.IntLit(1)), loweredRefinement(lowered));
		Refusal refusal = Out.onlyRefusal(CoreTestPort.plan(lowered, Set.of()));
		assertEquals(RefusalCode.REFINES_NON_PROCESS_STEP, refusal.code());
		assertEquals("C", refusal.site().element());
	}

	private static MClassInvariant invariant(org.tzi.use.uml.mm.MModel model, String name) {
		return model.classInvariants().stream().filter(i -> i.name().endsWith(name)).findFirst().orElseThrow();
	}
}
