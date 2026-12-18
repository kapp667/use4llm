package org.tzi.use.tla.read.slice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.tzi.use.tla.api.Always;
import org.tzi.use.tla.api.AssocRef;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.ClassSettings;
import org.tzi.use.tla.api.Draft;
import org.tzi.use.tla.api.ElementKind;
import org.tzi.use.tla.api.ElementRef;
import org.tzi.use.tla.api.ElementStatus;
import org.tzi.use.tla.api.Fairness;
import org.tzi.use.tla.api.Helper;
import org.tzi.use.tla.api.InitStatementRef;
import org.tzi.use.tla.api.InvariantName;
import org.tzi.use.tla.api.InvariantScope;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.LoweringRefusal;
import org.tzi.use.tla.api.ModelSettings;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.OmitReason;
import org.tzi.use.tla.api.Omitted;
import org.tzi.use.tla.api.OnElement;
import org.tzi.use.tla.api.OnModel;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.OpRole;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.PoolSize;
import org.tzi.use.tla.api.PostconditionRef;
import org.tzi.use.tla.api.ProcessBody;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Removed;
import org.tzi.use.tla.api.RemovedByCode;
import org.tzi.use.tla.api.RemovedByDependency;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.SettingsStep;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.Slice;
import org.tzi.use.tla.api.SliceEntry;
import org.tzi.use.tla.api.StateConstraint;
import org.tzi.use.tla.api.StateReduction;
import org.tzi.use.tla.api.TemporalProperty;
import org.tzi.use.tla.api.Translated;
import org.tzi.use.tla.api.TypeRef;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.read.ReadTestPort;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;

/**
 * Claims S1 to S16 of spec 16: the slicer gives every element of a draft one status. The judge is the category table and
 * the walk of shape.md, "Slicer". Each case builds the draft by hand from Ir records, so a case changes one thing, and
 * asserts the type of the outcome, the status of each named element and which elements remain in the model. A refusal is
 * asserted by its code and its element, never by its message text, except for the reason of an EMPTY_SLICE, which the
 * code carries only in its argument.
 */
class SlicerTest {
	private static final ClassRef C = new ClassRef("C");
	private static final Ir.Expr SELF = new Ir.VarRead("self");

	private static Ir.AttrRef attr(ClassRef cls, String name) {
		return new Ir.AttrRef(cls, name);
	}

	private static OpRef op(ClassRef cls, String name) {
		return new OpRef(cls, name);
	}

	private static Ir.Expr read(Ir.AttrRef a) {
		return new Ir.AttrRead(SELF, a);
	}

	private static Ir.Expr compare(Ir.CompareOp op, Ir.Expr a, long value) {
		return new Ir.Compare(op, a, new Ir.IntLit(value));
	}

	private static Ir.Body body(Ir.Stmt... stmts) {
		return new Ir.Body(List.of(new Ir.Step(new Ir.LabelRef("l"), Optional.empty(), List.of(stmts))));
	}

	private static Ir.Stmt assign(Ir.AttrRef a, long value) {
		return new Ir.AssignAttr(SELF, a, new Ir.IntLit(value));
	}

	private static Ir.Action step(OpRef op, List<Ir.Expr> pres, Ir.Stmt... stmts) {
		return new Ir.CallStep(op, pres, body(stmts), Map.of());
	}

	private static Ir.Invariant invariant(ClassRef cls, String name, Ir.Formula body) {
		return new Ir.Invariant(name, cls, body, false);
	}

	private static Ir.Formula holds(Ir.Expr e) {
		return new Ir.Holds(e);
	}

	private static SettingsStep settingsStep() {
		return new SettingsStep(Fairness.NONE, false, Map.of());
	}

	/** A refusal on one element, with a filler for each slot of the code's template. */
	private static Refusal refusal(RefusalCode code, String element) {
		int slots = code.format().split("\\{\\}", -1).length - 1;
		return Refusal.of(code, Site.of(element), java.util.Collections.nCopies(slots, "x").toArray());
	}

	private static OnElement on(ElementRef element, RefusalCode code) {
		return new OnElement(element, refusal(code, element.toString()));
	}

	/** A draft under construction: the lowered model, the settings, every element and every refusal. */
	private static final class Fx {
		private final List<ClassRef> pools = new ArrayList<>();
		private final List<Ir.AttrVar> attrs = new ArrayList<>();
		private final List<Ir.AssocVar> assocs = new ArrayList<>();
		private final List<Ir.Action> actions = new ArrayList<>();
		private final List<Ir.Invariant> invariants = new ArrayList<>();
		private final List<Ir.Query> queries = new ArrayList<>();
		private final List<ElementRef> elements = new ArrayList<>();
		private final List<LoweringRefusal> refusals = new ArrayList<>();
		private final Map<OpRef, OpRole> roles = new HashMap<>();
		private final Set<OpRef> soil = new LinkedHashSet<>();
		private final List<TemporalProperty> properties = new ArrayList<>();
		private Optional<Ir.InitCall> init = Optional.empty();
		private Optional<OpRef> initOp = Optional.empty();
		private Optional<StateReduction> reduction = Optional.empty();
		private Optional<Ir.Refinement> refinement = Optional.empty();

		Fx clazz(ClassRef cls, ElementRef... members) {
			pools.add(cls);
			return element(cls).element(members);
		}

		Fx element(ElementRef... refs) {
			elements.addAll(List.of(refs));
			return this;
		}

		Fx attr(Ir.AttrRef a) {
			attrs.add(new Ir.AttrVar(a, new Ir.IntT(), Optional.of(new Ir.IntLit(0))));
			return this;
		}

		Fx action(Ir.Action a) {
			actions.add(a);
			return this;
		}

		Fx role(OpRef op, OpRole role) {
			roles.put(op, role);
			return this;
		}

		Fx invariant(Ir.Invariant i) {
			invariants.add(i);
			return this;
		}

		Fx query(OpRef op, Ir.Expr body) {
			queries.add(new Ir.Query(op, List.of(), body));
			roles.put(op, new org.tzi.use.tla.api.Query());
			return this;
		}

		Fx refuse(LoweringRefusal r) {
			refusals.add(r);
			return this;
		}

		Fx soil(OpRef... ops) {
			soil.addAll(List.of(ops));
			return this;
		}

		Fx init(OpRef op, Ir.Body body) {
			init = Optional.of(new Ir.InitCall(op, body));
			initOp = Optional.of(op);
			return this;
		}

		Fx initNamed(OpRef op) {
			initOp = Optional.of(op);
			return this;
		}

		Fx property(TemporalProperty p) {
			properties.add(p);
			return this;
		}

		Fx reduction(StateReduction r) {
			reduction = Optional.of(r);
			return this;
		}

		Fx refinement(Ir.Mapped... maps) {
			refinement = Optional.of(new Ir.Refinement(List.of(maps)));
			return this;
		}

		Ir.Model model() {
			Ir.StateShape state = new Ir.StateShape(pools.stream().map(c -> new Ir.Pool(c, new PoolSize(1))).toList(), attrs, assocs);
			return new Ir.Model("M", List.of(), List.of(), state, init, actions, invariants, queries, refinement);
		}

		Fx reversed() {
			Fx copy = new Fx();
			copy.pools.addAll(pools);
			copy.attrs.addAll(attrs);
			copy.assocs.addAll(assocs);
			copy.actions.addAll(actions.reversed());
			copy.invariants.addAll(invariants.reversed());
			copy.queries.addAll(queries);
			copy.elements.addAll(elements);
			copy.refusals.addAll(refusals);
			copy.roles.putAll(roles);
			copy.soil.addAll(soil);
			copy.properties.addAll(properties);
			copy.init = init;
			copy.initOp = initOp;
			copy.reduction = reduction;
			copy.refinement = refinement;
			return copy;
		}

		Draft draft() {
			Map<ClassRef, ClassSettings> classes = new HashMap<>();
			pools.forEach(c -> classes.put(c, new ClassSettings(new PoolSize(1), true, false)));
			ModelSettings model = new ModelSettings(initOp, InvariantScope.EVERY_STATE, Map.of(), Map.of(), reduction, Optional.empty());
			Settings settings = new Settings(model, classes, roles, Map.of(), properties);
			return new Draft(model(), settings, elements, refusals, soil);
		}
	}

	private static Outcome<LoweredModel> slice(Fx fx) {
		return Slicer.slice(fx.draft(), Set.of());
	}

	private static LoweredModel lowered(Fx fx) {
		return Out.ok(slice(fx));
	}

	private static ElementStatus status(LoweredModel lowered, ElementRef element) {
		return lowered.slice().entries().stream().filter(e -> e.element().equals(element)).map(SliceEntry::status).findFirst()
				.orElseThrow(() -> new AssertionError(element + " has no entry in " + lowered.slice().entries()));
	}

	private static void assertRemovedByCode(LoweredModel lowered, ElementRef element, RefusalCode code) {
		RemovedByCode removed = assertInstanceOf(RemovedByCode.class, status(lowered, element), element.toString());
		assertEquals(code, removed.causes().head().code(), element.toString());
	}

	private static void assertRemovedByDependency(LoweredModel lowered, ElementRef element, ElementRef reads) {
		RemovedByDependency removed = assertInstanceOf(RemovedByDependency.class, status(lowered, element), element.toString());
		assertEquals(reads, removed.reads(), element.toString());
	}

	private static Set<ElementRef> removedElements(LoweredModel lowered) {
		Set<ElementRef> out = new LinkedHashSet<>();
		lowered.slice().entries().stream().filter(e -> e.status() instanceof Removed).forEach(e -> out.add(e.element()));
		return out;
	}

	@SuppressWarnings("unchecked")
	private static Refused<LoweredModel> refused(Outcome<LoweredModel> out) {
		return assertInstanceOf(Refused.class, out, out.toString());
	}

	/** The head refusal is EMPTY_SLICE with the reason, then the draft's own refusal, in draft order. */
	private static Refusal assertEmptySlice(Outcome<LoweredModel> out, String reason, RefusalCode thenCode, ElementRef thenSite) {
		Refused<LoweredModel> refused = refused(out);
		List<Refusal> all = refused.refusals().toList();
		assertEquals(2, all.size(), refused.toString());
		Refusal head = refused.refusals().head();
		assertEquals(RefusalCode.EMPTY_SLICE, head.code());
		assertTrue(head.message().contains(reason), "the reason " + reason + " in " + head.message());
		assertEquals(thenCode, all.get(1).code(), refused.toString());
		assertEquals(thenSite.toString(), all.get(1).site().element(), refused.toString());
		return head;
	}

	// ---- S1, S2: the category table ----

	private record Row(RefusalCode code, ElementKind kind) {
	}

	private static Stream<Arguments> categoryRows() {
		List<Row> rows = new ArrayList<>();
		Map<ElementKind, List<RefusalCode>> table = new java.util.LinkedHashMap<>();
		table.put(ElementKind.TYPE, List.of(RefusalCode.DATA_TYPE, RefusalCode.SIGNAL, RefusalCode.ENUM_TYPE));
		table.put(ElementKind.INVARIANT, List.of(RefusalCode.INACTIVE_INVARIANT, RefusalCode.NEGATED_INVARIANT, RefusalCode.EXISTENTIAL_INVARIANT,
				RefusalCode.ENABLED_OF_REFUSED_STEP, RefusalCode.REAL_TYPE, RefusalCode.BARE_POW, RefusalCode.SORT_STRING_KEY,
				RefusalCode.UNKNOWN_OPERATION, RefusalCode.UNKNOWN_EXPRESSION, RefusalCode.ENABLED_OUTSIDE_INVARIANT));
		table.put(ElementKind.CLASS, List.of(RefusalCode.GENERALIZATION, RefusalCode.ABSTRACT_CLASS, RefusalCode.STATE_MACHINE,
				RefusalCode.UNKNOWN_MODEL_ELEMENT));
		table.put(ElementKind.ATTRIBUTE, List.of(RefusalCode.DERIVED_ATTRIBUTE, RefusalCode.INIT_READS_STATE, RefusalCode.REAL_TYPE,
				RefusalCode.UNKNOWN_TYPE, RefusalCode.ENUM_TYPE, RefusalCode.BARE_POW, RefusalCode.SORT_STRING_KEY, RefusalCode.UNKNOWN_OPERATION,
				RefusalCode.UNKNOWN_EXPRESSION, RefusalCode.ENABLED_OUTSIDE_INVARIANT));
		table.put(ElementKind.ASSOCIATION, List.of(RefusalCode.ASSOCIATION_CLASS, RefusalCode.NARY_ASSOCIATION, RefusalCode.QUALIFIER,
				RefusalCode.ORDERED_END, RefusalCode.AGGREGATION, RefusalCode.DERIVED_END, RefusalCode.END_CONSTRAINT));
		table.put(ElementKind.OPERATION, List.of(RefusalCode.POSTCONDITION, RefusalCode.UNKNOWN_MODEL_ELEMENT, RefusalCode.REAL_TYPE,
				RefusalCode.BARE_POW, RefusalCode.SORT_STRING_KEY, RefusalCode.UNKNOWN_OPERATION, RefusalCode.UNKNOWN_EXPRESSION,
				RefusalCode.ENABLED_OUTSIDE_INVARIANT, RefusalCode.FOR_LOOP, RefusalCode.NESTED_BLOCK, RefusalCode.AWAIT_IN_NESTED_BLOCK,
				RefusalCode.AWAIT_NOT_FIRST, RefusalCode.CHOICE_OUTSIDE_PROCESS, RefusalCode.OUTPUT_STATEMENT, RefusalCode.UNLABELLED_WHILE,
				RefusalCode.UNLABELLED_WHILE_AWAIT, RefusalCode.UNKNOWN_STATEMENT, RefusalCode.PROCEDURE_RESULT));
		table.forEach((kind, codes) -> codes.forEach(c -> rows.add(new Row(c, kind))));
		return rows.stream().map(r -> Arguments.of(r.code(), r.kind()));
	}

	/** The element of a kind, hosted by the kept class. */
	private static ElementRef elementOf(ElementKind kind, ClassRef host) {
		return switch (kind) {
			case TYPE -> new TypeRef("t");
			case CLASS -> new ClassRef("X");
			case ATTRIBUTE -> attr(host, "x");
			case ASSOCIATION -> new AssocRef("x");
			case OPERATION -> op(host, "x");
			case INVARIANT -> new InvariantName(host, "x");
			default -> throw new IllegalArgumentException(kind.toString());
		};
	}

	@ParameterizedTest(name = "S1 {0} on a {1}")
	@MethodSource("categoryRows")
	void S1_eachRowOfTheCategoryTableGivesItsStatus(RefusalCode code, ElementKind kind) {
		ClassRef kept = new ClassRef("K");
		ElementRef element = elementOf(kind, kept);
		LoweredModel out = lowered(new Fx().clazz(kept).element(element).refuse(on(element, code)));
		ElementStatus status = status(out, element);
		boolean deadDeclaration = kind == ElementKind.TYPE;
		boolean notChecked = code == RefusalCode.INACTIVE_INVARIANT || code == RefusalCode.NEGATED_INVARIANT || code == RefusalCode.EXISTENTIAL_INVARIANT;
		if (deadDeclaration) {
			assertEquals(new Omitted(OmitReason.DEAD_DECLARATION), status, code + " on " + element);
		} else if (notChecked) {
			assertEquals(new Omitted(OmitReason.NOT_CHECKED), status, code + " on " + element);
		} else {
			assertRemovedByCode(out, element, code);
			assertEquals(refusal(code, element.toString()), assertInstanceOf(RemovedByCode.class, status).causes().head());
		}
		assertEquals(new Translated(), status(out, kept), "the kept class stays translated");
	}

	@Test
	void S2_anEnumTypeOnAnAttributeRemovesTheAttributeAndOnATypeOnlyOmitsIt() {
		ClassRef kept = new ClassRef("K");
		Ir.AttrRef attribute = attr(kept, "color");
		TypeRef type = new TypeRef("Color");
		LoweredModel out = lowered(new Fx().clazz(kept, attribute).element(type)
				.refuse(on(attribute, RefusalCode.ENUM_TYPE)).refuse(on(type, RefusalCode.ENUM_TYPE)));
		assertRemovedByCode(out, attribute, RefusalCode.ENUM_TYPE);
		assertEquals(new Omitted(OmitReason.DEAD_DECLARATION), status(out, type));
	}

	// ---- S3 to S6: the walk ----

	@Test
	void S3_aPostconditionRemovesItsOperationAndTheCallStepAndNamesItsPostconditionAsADependent() {
		OpRef operation = op(C, "op");
		PostconditionRef post = new PostconditionRef(operation, "post1");
		Ir.AttrRef n = attr(C, "n");
		Fx fx = new Fx().clazz(C, n, operation, post).attr(n).action(step(operation, List.of(), assign(n, 1)))
				.role(operation, settingsStep()).refuse(on(operation, RefusalCode.POSTCONDITION));
		LoweredModel out = lowered(fx);
		assertRemovedByCode(out, operation, RefusalCode.POSTCONDITION);
		assertRemovedByDependency(out, post, operation);
		assertEquals(new Translated(), status(out, n));
		assertTrue(out.model().actions().isEmpty(), "the CallStep of C::op is gone: " + out.model().actions());
		assertTrue(out.slice().removedSteps().contains(operation), out.slice().removedSteps().toString());
	}

	/** Class C with n and r, where r is refused as a Real. A step reads r, a step reads n, and an invariant reads each. */
	private static Fx realFixture() {
		Ir.AttrRef n = attr(C, "n");
		Ir.AttrRef r = attr(C, "r");
		OpRef readsR = op(C, "boost");
		OpRef readsN = op(C, "tick");
		return new Fx().clazz(C, n, r, readsN, readsR, new InvariantName(C, "Small"), new InvariantName(C, "Pos")).attr(n)
				.action(step(readsN, List.of(compare(Ir.CompareOp.LT, read(n), 3)), assign(n, 1)))
				.action(step(readsR, List.of(compare(Ir.CompareOp.GT, read(r), 1)), assign(n, 2)))
				.role(readsN, settingsStep()).role(readsR, settingsStep())
				.invariant(invariant(C, "Small", holds(compare(Ir.CompareOp.LE, read(n), 4))))
				.invariant(invariant(C, "Pos", holds(compare(Ir.CompareOp.GE, read(r), 0))))
				.refuse(on(r, RefusalCode.REAL_TYPE));
	}

	@Test
	void S4_aStepAndAnInvariantThatReadARemovedAttributeAreRemovedAndTheOthersStay() {
		LoweredModel out = lowered(realFixture());
		Ir.AttrRef r = attr(C, "r");
		assertRemovedByCode(out, r, RefusalCode.REAL_TYPE);
		assertRemovedByDependency(out, op(C, "boost"), r);
		assertRemovedByDependency(out, new InvariantName(C, "Pos"), r);
		assertEquals(new Translated(), status(out, op(C, "tick")));
		assertEquals(new Translated(), status(out, new InvariantName(C, "Small")));
		assertEquals(List.of("Small"), out.model().invariants().stream().map(Ir.Invariant::name).toList());
		assertEquals(List.of(op(C, "tick")), out.model().actions().stream().map(a -> ((Ir.CallStep) a).op()).toList());
	}

	@Test
	void S4_aModelWithARealAttributeEntersThroughTheReadPortAndKeepsOnlyWhatItTranslates() {
		String model = """
				@tla(domain_Integer="0..5", invariants="every-state")
				model Slice

				@tla(objects="1", step="new")
				class Counter
				attributes
				  n : Integer init: 0
				  r : Real init: 0.0
				operations
				  @tla(step="call")
				  tick()
				  begin
				    self.n := self.n + 1
				  end
				  pre below: self.n < 3
				  @tla(step="call")
				  boost()
				  begin
				    self.n := self.n + 2
				  end
				  pre rich: self.r > 1.0
				end

				constraints
				context Counter inv Small: self.n <= 4
				context Counter inv Pos: self.r >= 0.0
				""";
		LoweredModel out = Out.ok(Steps.read(model));
		ClassRef counter = new ClassRef("Counter");
		assertRemovedByCode(out, attr(counter, "r"), RefusalCode.REAL_TYPE);
		assertInstanceOf(Removed.class, status(out, op(counter, "boost")));
		assertInstanceOf(Removed.class, status(out, new InvariantName(counter, "Pos")));
		assertEquals(new Translated(), status(out, attr(counter, "n")));
		assertEquals(new Translated(), status(out, op(counter, "tick")));
		assertEquals(new Translated(), status(out, new InvariantName(counter, "Small")));
		assertFalse(out.slice().whole());
	}

	private static Fx processFixture(boolean helperReadsRefused) {
		ClassRef p = new ClassRef("P");
		Ir.AttrRef n = attr(p, "n");
		Ir.AttrRef bad = attr(p, "bad");
		OpRef run = op(p, "run");
		OpRef helper = op(p, "helper");
		InvariantName inv = new InvariantName(p, "Inv");
		Ir.Body helperBody = body(helperReadsRefused ? assign(bad, 1) : assign(n, 1));
		Ir.Body runBody = body(new Ir.ProcCall(helper, SELF, List.of()));
		Fx fx = new Fx().clazz(p, n, bad, run, helper, inv).attr(n)
				.action(new Ir.Processes(run, runBody, List.of(new Ir.Procedure(helper, List.of(), helperBody))))
				.role(run, new ProcessBody(Fairness.NONE)).role(helper, new Helper());
		return helperReadsRefused ? fx.refuse(on(bad, RefusalCode.REAL_TYPE)) : fx.refuse(on(inv, RefusalCode.UNKNOWN_OPERATION));
	}

	@Test
	void S5_aProcessAndItsProcedureStayWhenOnlyAnInvariantIsRefused() {
		ClassRef p = new ClassRef("P");
		LoweredModel out = lowered(processFixture(false));
		assertEquals(new Translated(), status(out, op(p, "run")));
		assertEquals(new Translated(), status(out, op(p, "helper")));
		assertRemovedByCode(out, new InvariantName(p, "Inv"), RefusalCode.UNKNOWN_OPERATION);
		assertEquals(1, out.model().actions().size());
	}

	@Test
	void S5_aProcedureThatReadsARefusedAttributeRemovesItsCallerAndTheProcessesAction() {
		ClassRef p = new ClassRef("P");
		LoweredModel out = lowered(processFixture(true));
		assertRemovedByDependency(out, op(p, "helper"), attr(p, "bad"));
		assertRemovedByDependency(out, op(p, "run"), op(p, "helper"));
		assertTrue(out.model().actions().isEmpty(), out.model().actions().toString());
		assertTrue(out.slice().removedSteps().containsAll(List.of(op(p, "run"), op(p, "helper"))), out.slice().removedSteps().toString());
	}

	@Test
	void S6_aRemovedClassRemovesItsMembersItsAssociationsAndTheInvariantsThatRangeOverIt() {
		ClassRef a = new ClassRef("A");
		ClassRef b = new ClassRef("B");
		Ir.AttrRef an = attr(a, "n");
		Ir.AttrRef bx = attr(b, "x");
		OpRef bop = op(b, "op");
		InvariantName onB = new InvariantName(b, "InvB");
		InvariantName onA = new InvariantName(a, "InvA");
		AssocRef assoc = new AssocRef("AB");
		Fx fx = new Fx().clazz(a, an).attr(an).element(b, bx, bop, assoc, onB, onA).refuse(on(b, RefusalCode.GENERALIZATION))
				.invariant(invariant(a, "InvA", new Ir.ForAllObj(new Ir.LocalRef("o"), b, holds(new Ir.BoolLit(true)))));
		fx.assocs.add(new Ir.AssocVar("AB", new Ir.End("a", a, new Ir.Multiplicity(0, OptionalInt.empty())),
				new Ir.End("b", b, new Ir.Multiplicity(0, OptionalInt.empty()))));
		LoweredModel out = lowered(fx);
		assertRemovedByCode(out, b, RefusalCode.GENERALIZATION);
		for (ElementRef member : List.of(bx, bop, onB, assoc, onA)) {
			assertRemovedByDependency(out, member, b);
		}
		assertEquals(new Translated(), status(out, an));
		assertTrue(out.model().invariants().isEmpty());
		assertTrue(out.model().state().assocs().isEmpty());
	}

	// ---- S7: NOT_RUN ----

	@Test
	void S7_anOperationWithASoilBodyThatNothingReachesIsNotRunAndAnUncalledQueryStaysTranslated() {
		Ir.AttrRef n = attr(C, "n");
		OpRef tick = op(C, "tick");
		OpRef reset = op(C, "reset");
		OpRef query = op(C, "q");
		Fx fx = new Fx().clazz(C, n, tick, reset, query).attr(n).action(step(tick, List.of(), assign(n, 1)))
				.role(tick, settingsStep()).query(query, compare(Ir.CompareOp.GT, read(n), 0)).soil(tick, reset);
		LoweredModel out = lowered(fx);
		assertEquals(new Omitted(OmitReason.NOT_RUN), status(out, reset));
		assertFalse(out.slice().whole());
		assertEquals(new Translated(), status(out, tick));
		assertEquals(new Translated(), status(out, query));
		assertEquals(1, out.model().queries().size());
	}

	// ---- S8: a setting that reads a removed element ----

	private static Fx settingFixture() {
		Ir.AttrRef n = attr(C, "n");
		Ir.AttrRef r = attr(C, "r");
		OpRef q = op(C, "q");
		return new Fx().clazz(C, n, r, q).attr(n).query(q, compare(Ir.CompareOp.GT, read(r), 0)).refuse(on(r, RefusalCode.REAL_TYPE));
	}

	private static void assertSettingReadsRemoved(Fx fx) {
		Refused<LoweredModel> refused = refused(slice(fx));
		assertEquals(1, refused.refusals().toList().size(), refused.toString());
		Refusal only = refused.refusals().head();
		assertEquals(RefusalCode.SETTING_READS_REMOVED, only.code());
		assertTrue(only.message().contains("C::q") || only.message().contains("C::r"), "names the removed element: " + only.message());
	}

	@Test
	void S8_aPropertyOverAQueryThatReadsARemovedAttributeIsRefused() {
		assertSettingReadsRemoved(settingFixture().property(new Always(op(C, "q"))));
	}

	@Test
	void S8_aStateConstraintOverAQueryThatReadsARemovedAttributeIsRefused() {
		assertSettingReadsRemoved(settingFixture().reduction(new StateConstraint(op(C, "q"))));
	}

	@Test
	void S8_aRefinementMapOfARemovedAttributeIsRefused() {
		assertSettingReadsRemoved(settingFixture().refinement(new Ir.Mapped(attr(C, "r"), new Ir.IntLit(1))));
	}

	@Test
	void S8_theSameDraftWithNoSettingThatReadsTheRemovedAttributeIsASlice() {
		assertInstanceOf(Ok.class, slice(settingFixture()));
	}

	// ---- S9: a refusal with no row refuses the whole model ----

	@Test
	void S9_aCodeWithNoRowAndACodeOnAKindItsRowDoesNotListRefuseWithEveryRefusalInDraftOrder() {
		Ir.AttrRef n = attr(C, "n");
		Ir.AttrRef r = attr(C, "r");
		Fx fx = new Fx().clazz(C, n, r).attr(n).refuse(new OnModel(refusal(RefusalCode.IMPORTED_MODEL, "-")))
				.refuse(on(r, RefusalCode.REAL_TYPE)).refuse(on(n, RefusalCode.SETTING_TWO_ROLES)).refuse(on(n, RefusalCode.POSTCONDITION));
		assertEquals(List.of(RefusalCode.IMPORTED_MODEL, RefusalCode.REAL_TYPE, RefusalCode.SETTING_TWO_ROLES, RefusalCode.POSTCONDITION),
				refused(slice(fx)).refusals().toList().stream().map(Refusal::code).toList());
	}

	private static Stream<Arguments> wholeModelRefusals() {
		Ir.AttrRef n = attr(C, "n");
		return Stream.of(Arguments.of(RefusalCode.IMPORTED_MODEL, new OnModel(refusal(RefusalCode.IMPORTED_MODEL, "-"))),
				Arguments.of(RefusalCode.SETTING_TWO_ROLES, on(n, RefusalCode.SETTING_TWO_ROLES)),
				Arguments.of(RefusalCode.POSTCONDITION, on(n, RefusalCode.POSTCONDITION)));
	}

	@ParameterizedTest(name = "S9 {0} alone")
	@MethodSource("wholeModelRefusals")
	void S9_eachOfThemAloneRefusesTheWholeModel(RefusalCode code, LoweringRefusal refusal) {
		Ir.AttrRef n = attr(C, "n");
		Refused<LoweredModel> refused = refused(slice(new Fx().clazz(C, n).attr(n).refuse(refusal)));
		assertEquals(List.of(code), refused.refusals().toList().stream().map(Refusal::code).toList());
	}

	// ---- S10 to S14: the init projection and the empty slice ----

	private static Fx initFixture(Ir.Body initBody) {
		Ir.AttrRef n = attr(C, "n");
		Ir.AttrRef r = attr(C, "r");
		OpRef setup = op(C, "setup");
		return new Fx().clazz(C, n, r, setup).attr(n).init(setup, initBody).refuse(on(r, RefusalCode.REAL_TYPE));
	}

	@Test
	void S10_anInitStatementThatWritesOnlyRemovedStateIsDroppedAndNamedRightAfterTheInitOperation() {
		Ir.Expr var = new Ir.VarRead("c");
		Ir.Stmt create = new Ir.Create(new Ir.LocalRef("c"), C);
		Ir.Stmt setN = new Ir.AssignAttr(var, attr(C, "n"), new Ir.IntLit(1));
		Ir.Stmt setR = new Ir.AssignAttr(var, attr(C, "r"), new Ir.IntLit(1));
		LoweredModel out = lowered(initFixture(body(create, setN, setR)));
		List<ElementRef> order = out.slice().entries().stream().map(SliceEntry::element).toList();
		InitStatementRef dropped = new InitStatementRef(op(C, "setup"), 2);
		assertRemovedByDependency(out, dropped, attr(C, "r"));
		assertEquals(order.indexOf(op(C, "setup")) + 1, order.indexOf(dropped), "init#2 follows the init operation: " + order);
		List<Ir.Stmt> kept = out.model().init().orElseThrow().body().steps().stream().flatMap(s -> s.stmts().stream()).toList();
		assertEquals(List.of(create, setN), kept);
		assertEquals(new Translated(), status(out, op(C, "setup")));
	}

	@Test
	void S11_aTopLevelCallThatWritesKeptAndRemovedStateEmptiesTheSlice() {
		OpRef both = op(C, "both");
		Ir.Body initBody = body(new Ir.Create(new Ir.LocalRef("c"), C), new Ir.ProcCall(both, new Ir.VarRead("c"), List.of()));
		Fx fx = initFixture(initBody).element(both).action(step(both, List.of(), assign(attr(C, "n"), 1), assign(attr(C, "r"), 1)))
				.role(both, settingsStep());
		assertEmptySlice(slice(fx), "INIT_USES_REMOVED", RefusalCode.REAL_TYPE, attr(C, "r"));
	}

	@Test
	void S12_anInitStepWhoseAwaitReadsARemovedAttributeEmptiesTheSliceAndNamesTheLabel() {
		Ir.Body initBody = new Ir.Body(List.of(new Ir.Step(new Ir.LabelRef("waitForR"), Optional.of(compare(Ir.CompareOp.GT, read(attr(C, "r")), 0)),
				List.of(new Ir.Skip()))));
		Outcome<LoweredModel> out = slice(initFixture(initBody));
		Refusal head = assertEmptySlice(out, "INIT_USES_REMOVED", RefusalCode.REAL_TYPE, attr(C, "r"));
		assertTrue((head.message() + head.site().element()).contains("waitForR"), head.message());
	}

	@Test
	void S13_aRemovedInitOperationEmptiesTheSlice() {
		Ir.AttrRef n = attr(C, "n");
		OpRef setup = op(C, "setup");
		Fx fx = new Fx().clazz(C, n, setup).attr(n).initNamed(setup).refuse(on(setup, RefusalCode.UNKNOWN_OPERATION));
		assertEmptySlice(slice(fx), "INIT_OPERATION_REMOVED", RefusalCode.UNKNOWN_OPERATION, setup);
	}

	@Test
	void S14_aDraftWithNoClassIsRefusedAsNoClassWithNoElementAndNoPluginError() {
		Outcome<LoweredModel> none = slice(new Fx().element(new TypeRef("t")));
		Refused<LoweredModel> noPool = refused(none);
		assertEquals(1, noPool.refusals().toList().size(), noPool.toString());
		assertEquals(RefusalCode.EMPTY_SLICE, noPool.refusals().head().code());
		assertTrue(noPool.refusals().head().message().contains("NO_CLASS"), noPool.toString());
		assertEquals("-", noPool.refusals().head().site().element());
		ClassRef only = new ClassRef("D");
		Outcome<LoweredModel> removed = slice(new Fx().clazz(only, attr(only, "n")).refuse(on(only, RefusalCode.GENERALIZATION)));
		Refusal head = assertEmptySlice(removed, "NO_CLASS", RefusalCode.GENERALIZATION, only);
		assertEquals("-", head.site().element());
	}

	// ---- S15, S16 ----

	@Test
	void S15_theRemovedSetDoesNotDependOnTheOrderOfActionsAndInvariants() {
		Fx fx = realFixture();
		Set<ElementRef> removed = removedElements(lowered(fx));
		assertFalse(removed.isEmpty());
		assertEquals(removed, removedElements(lowered(fx.reversed())));
	}

	@Test
	void S16_aModelWithNoRefusalKeepsEveryElementAndEveryStepButTheNotRunOperations() {
		Ir.AttrRef n = attr(C, "n");
		OpRef tick = op(C, "tick");
		OpRef reset = op(C, "reset");
		Fx fx = new Fx().clazz(C, n, tick, reset, new InvariantName(C, "Small")).attr(n)
				.action(step(tick, List.of(compare(Ir.CompareOp.LT, read(n), 3)), assign(n, 1)))
				.role(tick, settingsStep()).invariant(invariant(C, "Small", holds(compare(Ir.CompareOp.LE, read(n), 4)))).soil(tick, reset);
		Draft draft = fx.draft();
		LoweredModel out = Out.ok(Slicer.slice(draft, Set.of()));
		assertEquals(draft.model(), out.model());
		assertEquals(draft.elements(), out.slice().entries().stream().map(SliceEntry::element).toList());
		for (SliceEntry e : out.slice().entries()) {
			assertEquals(e.element().equals(reset) ? new Omitted(OmitReason.NOT_RUN) : new Translated(), e.status(), e.element().toString());
		}
		assertTrue(out.slice().removedSteps().isEmpty());
	}

	// ---- C16c: the refusal of an invariant lands on the invariant, and an EMPTY_SLICE carries its slice ----

	private static final ClassRef COUNTER = new ClassRef("Counter");

	/** The test resource models/NAME.use, read through the USE adapter like a loaded model. */
	private static Outcome<LoweredModel> readModel(String name) {
		return ReadTestPort.read(Optional.of(Models.compile(Env.resource("models/" + name + ".use"))), new NoConstants(), Set.of());
	}

	private static List<String> invariantNames(LoweredModel lowered) {
		return lowered.model().invariants().stream().map(Ir.Invariant::name).toList();
	}

	@Test
	void C16c_1_anAttributeAndAnInvariantOfOneQualifiedNameGetTheirOwnStatus() {
		LoweredModel out = Out.ok(readModel("u16c-attr"));
		InvariantName n = new InvariantName(COUNTER, "n");
		assertRemovedByCode(out, n, RefusalCode.UNKNOWN_OPERATION);
		assertEquals(1, ((RemovedByCode) status(out, n)).causes().toList().size(), status(out, n).toString());
		assertEquals(new Translated(), status(out, attr(COUNTER, "n")));
		assertEquals(List.of("Small"), invariantNames(out));
	}

	@Test
	void C16c_2_anOperationWithAPostconditionAndAnInvariantOfOneQualifiedNameGetTheirOwnStatus() {
		LoweredModel out = Out.ok(readModel("u16c-op"));
		OpRef tick = op(COUNTER, "tick");
		assertRemovedByCode(out, tick, RefusalCode.POSTCONDITION);
		assertRemovedByDependency(out, new PostconditionRef(tick, "up"), tick);
		assertEquals(new Translated(), status(out, new InvariantName(COUNTER, "tick")));
		assertEquals(new Translated(), status(out, op(COUNTER, "bump")));
		assertEquals(List.of("tick"), invariantNames(out));
	}

	/** Every element of the draft once, plus the extra ones, and none of them omitted: no kept element runs. */
	private static Slice assertDecidedSlice(Outcome<LoweredModel> out, Draft draft, ElementRef... extra) {
		Slice slice = refused(out).slice().orElseThrow(() -> new AssertionError("the refusal carries no slice: " + out));
		List<ElementRef> listed = slice.entries().stream().map(SliceEntry::element).toList();
		assertEquals(draft.elements().size() + extra.length, listed.size(), listed.toString());
		assertTrue(listed.containsAll(draft.elements()), "every element of the draft in " + listed);
		assertTrue(listed.containsAll(List.of(extra)), "the dropped init statements in " + listed);
		assertEquals(Set.copyOf(listed).size(), listed.size(), "each element once: " + listed);
		for (SliceEntry e : slice.entries()) {
			assertFalse(e.status() instanceof Omitted, e.element() + " is " + e.status());
		}
		return slice;
	}

	private static ElementStatus statusIn(Slice slice, ElementRef element) {
		return slice.entries().stream().filter(e -> e.element().equals(element)).map(SliceEntry::status).findFirst().orElseThrow();
	}

	@Test
	void C16c_6_anEmptySliceForNoClassCarriesTheStatusOfEveryElement() {
		ClassRef only = new ClassRef("D");
		OpRef reset = op(only, "reset");
		Fx fx = new Fx().clazz(only, attr(only, "n"), reset).refuse(on(only, RefusalCode.GENERALIZATION)).soil(reset);
		Outcome<LoweredModel> out = slice(fx);
		assertEmptySlice(out, "NO_CLASS", RefusalCode.GENERALIZATION, only);
		Slice slice = assertDecidedSlice(out, fx.draft());
		assertInstanceOf(RemovedByCode.class, statusIn(slice, only));
	}

	@Test
	void C16c_6_anEmptySliceForARemovedInitOperationCarriesTheStatusOfEveryElement() {
		Ir.AttrRef n = attr(C, "n");
		OpRef setup = op(C, "setup");
		OpRef reset = op(C, "reset");
		Fx fx = new Fx().clazz(C, n, setup, reset).attr(n).initNamed(setup).refuse(on(setup, RefusalCode.UNKNOWN_OPERATION)).soil(reset);
		Outcome<LoweredModel> out = slice(fx);
		assertEmptySlice(out, "INIT_OPERATION_REMOVED", RefusalCode.UNKNOWN_OPERATION, setup);
		Slice slice = assertDecidedSlice(out, fx.draft());
		assertInstanceOf(RemovedByCode.class, statusIn(slice, setup));
		assertEquals(new Translated(), statusIn(slice, n));
		assertEquals(new Translated(), statusIn(slice, reset));
	}

	@Test
	void C16c_6_anEmptySliceForAnInitThatUsesRemovedStateCarriesTheStatusOfEveryElementAndTheDroppedInitStatements() {
		OpRef both = op(C, "both");
		OpRef reset = op(C, "reset");
		Ir.Expr var = new Ir.VarRead("c");
		Ir.Stmt create = new Ir.Create(new Ir.LocalRef("c"), C);
		Ir.Stmt setR = new Ir.AssignAttr(var, attr(C, "r"), new Ir.IntLit(1));
		Ir.Stmt call = new Ir.ProcCall(both, var, List.of());
		Fx fx = initFixture(body(create, setR, call)).element(both, reset)
				.action(step(both, List.of(), assign(attr(C, "n"), 1), assign(attr(C, "r"), 1))).role(both, settingsStep()).soil(reset);
		Outcome<LoweredModel> out = slice(fx);
		assertEmptySlice(out, "INIT_USES_REMOVED", RefusalCode.REAL_TYPE, attr(C, "r"));
		InitStatementRef dropped = new InitStatementRef(op(C, "setup"), 1);
		Slice slice = assertDecidedSlice(out, fx.draft(), dropped);
		RemovedByDependency removed = assertInstanceOf(RemovedByDependency.class, statusIn(slice, dropped), dropped.toString());
		assertEquals(attr(C, "r"), removed.reads());
		assertEquals(new Translated(), statusIn(slice, reset));
	}
}
