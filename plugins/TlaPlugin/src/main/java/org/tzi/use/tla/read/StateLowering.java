package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.ClassSettings;
import org.tzi.use.tla.api.ConcurrentCalls;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.OpRole;
import org.tzi.use.tla.api.ProcessBody;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.SettingsStep;
import org.tzi.use.uml.mm.MAggregationKind;
import org.tzi.use.uml.mm.MAssociation;
import org.tzi.use.uml.mm.MAssociationClass;
import org.tzi.use.uml.mm.MAssociationEnd;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MClassInvariant;
import org.tzi.use.uml.mm.MMultiplicity;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.MPrePostCondition;
import org.tzi.use.uml.ocl.type.CollectionType;
import org.tzi.use.uml.ocl.type.MapType;
import org.tzi.use.uml.ocl.type.TupleType;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.value.BooleanValue;
import org.tzi.use.uml.ocl.value.CollectionValue;
import org.tzi.use.uml.ocl.value.IntegerValue;
import org.tzi.use.uml.ocl.value.SequenceValue;
import org.tzi.use.uml.ocl.value.StringValue;
import org.tzi.use.uml.ocl.value.UndefinedValue;
import org.tzi.use.uml.ocl.value.Value;

/**
 * Lowers the model into the intermediate model. The allow-list of the spec's section 2.2 is the order of the
 * steps of {@link #lower}: each accessor of MModel that returns a collection has one step, and each step either
 * accepts the elements or refuses them with the code of its row.
 */
final class StateLowering {
	private final Source source;
	private final Settings settings;
	private final Refusals refusals;
	private final MModel model;

	private StateLowering(Source source, Settings settings, Refusals refusals) {
		this.source = source;
		this.settings = settings;
		this.refusals = refusals;
		this.model = source.model();
	}

	static org.tzi.use.tla.api.Draft lower(Source source, Settings settings, Refusals refusals) {
		return new StateLowering(source, settings, refusals).run();
	}

	private org.tzi.use.tla.api.Draft run() {
		modelLevel();
		List<MClass> classes = new ArrayList<>();
		for (MClass cls : model.classes()) {
			if (!(cls instanceof MAssociationClass)) {
				classes.add(cls);
			}
		}
		classes.sort(Comparator.comparing(MClass::name));
		List<Ir.Pool> pools = new ArrayList<>();
		List<Ir.AttrVar> attrs = new ArrayList<>();
		for (MClass cls : classes) {
			classShape(cls, pools, attrs);
		}
		List<Ir.AssocVar> assocs = associations();
		List<Ir.Constant> constants = constants();
		List<Ir.Assume> assumes = assumes();
		List<Ir.Action> actions = new ArrayList<>();
		for (MClass cls : classes) {
			ClassSettings cs = settings.classes().get(new ClassRef(cls.name()));
			if (cs != null && cs.envCreates()) {
				actions.add(new Ir.CreateStep(new ClassRef(cls.name())));
			}
		}
		Optional<Ir.InitCall> init = Optional.empty();
		for (MClass cls : classes) {
			for (MOperation op : sorted(cls.operations())) {
				Optional<Ir.Action> call = operation(cls, op);
				call.ifPresent(actions::add);
				if (settings.model().init().equals(Optional.of(opRef(cls, op))) && op.hasStatement()) {
					OpRef ref = opRef(cls, op);
					op.paramList().forEach(p -> refusals.refuse(RefusalCode.UNKNOWN_MODEL_ELEMENT, ref.toString(),
							"a parameter of the init operation, which no caller binds: " + p.name() + " of " + ref));
					init = Optional.of(new Ir.InitCall(ref, checked(asserts(ref, op), BodyLowering.lower(refusals, ref, op.getStatement()))));
				}
			}
		}
		List<Ir.Invariant> invariants = invariants();
		Optional<Ir.Refinement> refinement = refinement();
		Ir.Model lowered = new Ir.Model(model.name(), constants, assumes, new Ir.StateShape(pools, attrs, assocs), init, actions, invariants, queries(), refinement);
		List<org.tzi.use.tla.api.ElementRef> elements = elements(classes);
		return new org.tzi.use.tla.api.Draft(lowered, settings, elements, onElements(elements), soilBodies(classes));
	}

	/** The preconditions of an operation, each as an assert: a run stops where USE refuses the call. */
	private List<Ir.Assert> asserts(OpRef ref, MOperation op) {
		ExprLowering exprs = new ExprLowering(refusals, ref.toString());
		List<Ir.Assert> out = new ArrayList<>();
		for (MPrePostCondition pre : op.preConditions()) {
			exprs.lower(pre.expression()).ifPresent(e -> out.add(new Ir.Assert(e, "precondition " + pre.name())));
		}
		return out;
	}

	/** The body with the asserts at the start of its first step. */
	private static Ir.Body checked(List<Ir.Assert> asserts, Ir.Body body) {
		List<Ir.Step> steps = new ArrayList<>(body.steps());
		List<Ir.Stmt> stmts = new ArrayList<>(asserts);
		stmts.addAll(steps.get(0).stmts());
		steps.set(0, new Ir.Step(steps.get(0).label(), steps.get(0).await(), stmts));
		return new Ir.Body(steps, body.locals());
	}

	private List<org.tzi.use.tla.api.ElementRef> elements(List<MClass> classes) {
		List<org.tzi.use.tla.api.ElementRef> out = new ArrayList<>();
		model.enumTypes().forEach(e -> out.add(new org.tzi.use.tla.api.TypeRef(e.name())));
		model.dataTypes().forEach(d -> out.add(new org.tzi.use.tla.api.TypeRef(d.name())));
		model.getSignals().forEach(s -> out.add(new org.tzi.use.tla.api.TypeRef(s.name())));
		for (MClass cls : classes) {
			out.add(new ClassRef(cls.name()));
			List<MAttribute> own = new ArrayList<>(cls.attributes());
			own.sort(Comparator.comparingInt(MAttribute::getPositionInModel).thenComparing(MAttribute::name));
			own.forEach(a -> out.add(new Ir.AttrRef(new ClassRef(cls.name()), a.name())));
			for (MOperation op : sorted(cls.operations())) {
				OpRef ref = opRef(cls, op);
				out.add(ref);
				op.postConditions().forEach(post -> out.add(new org.tzi.use.tla.api.PostconditionRef(ref, post.name())));
			}
		}
		List<MAssociation> assocs = new ArrayList<>(model.associations());
		assocs.sort(Comparator.comparing(MAssociation::name));
		assocs.forEach(a -> out.add(new org.tzi.use.tla.api.AssocRef(a.name())));
		List<MClassInvariant> invs = new ArrayList<>(model.classInvariants());
		invs.sort(Comparator.comparingInt(MClassInvariant::getPositionInModel).thenComparing(MClassInvariant::qualifiedName));
		invs.forEach(i -> out.add(new org.tzi.use.tla.api.InvariantName(new ClassRef(i.cls().name()), i.name().substring(i.name().lastIndexOf(':') + 1))));
		new java.util.TreeSet<>(model.constants().keySet()).forEach(c -> out.add(new org.tzi.use.tla.api.ConstantRef(c)));
		return out;
	}

	/**
	 * Each refusal on the element entered when it was raised, else on the one element other than an invariant that its
	 * site names, else on the model.
	 */
	private List<org.tzi.use.tla.api.LoweringRefusal> onElements(List<org.tzi.use.tla.api.ElementRef> elements) {
		Map<String, List<org.tzi.use.tla.api.ElementRef>> bySite = new java.util.HashMap<>();
		elements.forEach(e -> bySite.computeIfAbsent(e.toString(), k -> new ArrayList<>()).add(e));
		List<org.tzi.use.tla.api.LoweringRefusal> out = new ArrayList<>();
		for (int i = 0; i < refusals.all().size(); i++) {
			org.tzi.use.tla.api.Refusal r = refusals.all().get(i);
			Optional<org.tzi.use.tla.api.ElementRef> owner = refusals.owner(i);
			if (owner.isPresent()) {
				out.add(new org.tzi.use.tla.api.OnElement(owner.get(), r));
				continue;
			}
			// Only invariants() enters an owner, so a refusal raised with no owner never names an invariant.
			List<org.tzi.use.tla.api.ElementRef> named = bySite.getOrDefault(r.site().element(), List.of()).stream()
					.filter(e -> !(e instanceof org.tzi.use.tla.api.InvariantName)).toList();
			out.add(named.size() == 1 ? new org.tzi.use.tla.api.OnElement(named.get(0), r) : new org.tzi.use.tla.api.OnModel(r));
		}
		return out;
	}

	/** The operations that USE can run: a SOIL body, or no body at all, which USE runs by openter and opexit. Not a query. */
	private static java.util.Set<OpRef> soilBodies(List<MClass> classes) {
		java.util.Set<OpRef> out = new java.util.LinkedHashSet<>();
		for (MClass cls : classes) {
			cls.operations().stream().filter(op -> !op.hasExpression()).forEach(op -> out.add(opRef(cls, op)));
		}
		return out;
	}

	/**
	 * The Boolean queries that the temporal properties name, then the queries that an expression calls, each once, in
	 * the order of first use. Lowering a query's body can note more queries, so the loop runs until none is new.
	 */
	private List<Ir.Query> queries() {
		java.util.Set<OpRef> named = new java.util.LinkedHashSet<>();
		for (org.tzi.use.tla.api.TemporalProperty p : settings.properties()) {
			switch (p) {
				case org.tzi.use.tla.api.Always a -> named.add(a.query());
				case org.tzi.use.tla.api.Eventually e -> named.add(e.query());
				case org.tzi.use.tla.api.InfinitelyOften i -> named.add(i.query());
				case org.tzi.use.tla.api.LeadsTo l -> {
					named.add(l.from());
					named.add(l.to());
				}
			}
		}
		List<Ir.Query> out = new ArrayList<>();
		for (OpRef ref : named) {
			query(ref, model.getClass(ref.cls().name()).operation(ref.name(), true), out);
		}
		boolean grew = true;
		while (grew) {
			grew = false;
			for (java.util.Map.Entry<OpRef, MOperation> e : List.copyOf(refusals.queries().entrySet())) {
				if (named.add(e.getKey())) {
					query(e.getKey(), e.getValue(), out);
					grew = true;
				}
			}
		}
		return out;
	}

	private void query(OpRef ref, MOperation op, List<Ir.Query> out) {
		List<String> params = new ArrayList<>();
		for (int i = 0; i < op.paramList().size(); i++) {
			params.add(op.paramList().varDecl(i).name());
		}
		new ExprLowering(refusals, ref.toString()).lower(op.expression()).ifPresent(b -> out.add(new Ir.Query(ref, params, asserts(ref, op), b)));
	}

	private static OpRef opRef(MClass cls, MOperation op) {
		return new OpRef(new ClassRef(cls.name()), op.name());
	}

	private static List<MOperation> sorted(List<MOperation> ops) {
		List<MOperation> out = new ArrayList<>(ops);
		out.sort(Comparator.comparingInt(MOperation::getPositionInModel).thenComparing(MOperation::name));
		return out;
	}

	/** Rows A1 to A4 and A13: what a model may not hold. */
	private void modelLevel() {
		model.getImportedModels().forEach(m -> refusals.refuse(RefusalCode.IMPORTED_MODEL, m.name(), "imported model " + m.name()));
		model.dataTypes().forEach(d -> refusals.refuse(RefusalCode.DATA_TYPE, d.name(), "data type " + d.name()));
		model.getSignals().forEach(s -> refusals.refuse(RefusalCode.SIGNAL, s.name(), "signal " + s.name()));
		model.enumTypes().forEach(e -> refusals.refuse(RefusalCode.ENUM_TYPE, e.name(), "enum " + e.name()));
	}

	/**
	 * refines atomic: none when the model has no refines clause, else each map line lowered over self, ordered by class
	 * and attribute. USE's compiler refuses a map of a local, a program counter or an association (2.14).
	 */
	private Optional<Ir.Refinement> refinement() {
		Map<MAttribute, Expression> map = model.refinement();
		if (map == null) {
			return Optional.empty();
		}
		List<Ir.Mapped> out = new ArrayList<>();
		List<MAttribute> attrs = new ArrayList<>(map.keySet());
		attrs.sort(Comparator.comparing((MAttribute a) -> a.owner().name()).thenComparing(MAttribute::name));
		for (MAttribute attr : attrs) {
			Ir.AttrRef ref = new Ir.AttrRef(new ClassRef(attr.owner().name()), attr.name());
			new ExprLowering(refusals, ref.cls().name() + "::" + attr.name()).lower(map.get(attr)).ifPresent(v -> out.add(new Ir.Mapped(ref, v)));
		}
		return Optional.of(new Ir.Refinement(out));
	}

	/** Rows A5 and A6: one class, its pool and its attributes. */
	private void classShape(MClass cls, List<Ir.Pool> pools, List<Ir.AttrVar> attrs) {
		String name = cls.name();
		if (!cls.parents().isEmpty() || !cls.children().isEmpty()) {
			if (!cls.parents().isEmpty()) {
				refusals.refuse(RefusalCode.GENERALIZATION, name, "a generalization of class " + name);
			}
		}
		if (cls.isAbstract()) {
			refusals.refuse(RefusalCode.ABSTRACT_CLASS, name, "abstract class " + name);
		}
		if (!cls.getOwnedProtocolStateMachines().isEmpty()) {
			refusals.refuse(RefusalCode.STATE_MACHINE, name, "a state machine of class " + name);
		}
		ClassSettings cs = settings.classes().get(new ClassRef(name));
		if (cs == null) {
			refusals.refuse(RefusalCode.UNKNOWN_MODEL_ELEMENT, name, "class " + name + " without an objects setting");
		} else {
			pools.add(new Ir.Pool(new ClassRef(name), cs.objects()));
		}
		List<MAttribute> own = new ArrayList<>(cls.attributes());
		own.sort(Comparator.comparingInt(MAttribute::getPositionInModel).thenComparing(MAttribute::name));
		for (MAttribute attr : own) {
			attribute(cls, attr).ifPresent(attrs::add);
		}
	}

	private Optional<Ir.AttrVar> attribute(MClass cls, MAttribute attr) {
		String element = cls.name() + "::" + attr.name();
		if (attr.isDerived()) {
			refusals.refuse(RefusalCode.DERIVED_ATTRIBUTE, element, "derived attribute " + element);
			return Optional.empty();
		}
		Optional<Ir.TypeTag> type = type(attr.type(), element);
		if (type.isEmpty()) {
			return Optional.empty();
		}
		Optional<Ir.Expr> init = Optional.empty();
		if (attr.hasInitExpression()) {
			Optional<Ir.Expr> lowered = new ExprLowering(refusals, element).lower(attr.getInitExpression().get());
			if (lowered.isEmpty()) {
				return Optional.empty();
			}
			if (!closed(lowered.get(), java.util.Set.of())) {
				refusals.refuse(RefusalCode.INIT_READS_STATE, element, "init of " + element);
				return Optional.empty();
			}
			init = lowered;
		}
		return Optional.of(new Ir.AttrVar(new Ir.AttrRef(new ClassRef(cls.name()), attr.name()), type.get(), init));
	}

	/**
	 * An init expression reads no attribute, no object set, no query and no variable but those it binds itself. No
	 * default case, so an expression added later has to state its answer.
	 */
	private static boolean closed(Ir.Expr e, java.util.Set<String> bound) {
		return switch (e) {
			case Ir.IntLit x -> true;
			case Ir.BoolLit x -> true;
			case Ir.StrLit x -> true;
			case Ir.UndefLit x -> true;
			case Ir.ConstRef x -> true;
			case Ir.VarRead x -> bound.contains(x.name());
			case Ir.AttrRead x -> false;
			case Ir.AllOf x -> false;
			case Ir.QueryCall x -> false;
			case Ir.Quant x -> false;
			case Ir.SetLit x -> allClosed(x.elements(), bound);
			case Ir.SeqLit x -> allClosed(x.elements(), bound);
			case Ir.Arith x -> allClosed(List.of(x.a(), x.b()), bound);
			case Ir.Compare x -> allClosed(List.of(x.a(), x.b()), bound);
			case Ir.BoolOp x -> allClosed(x.args(), bound);
			case Ir.IsUndef x -> closed(x.e(), bound);
			case Ir.SetOp x -> allClosed(List.of(x.x(), x.s()), bound);
			case Ir.IfThen x -> allClosed(List.of(x.cond(), x.then(), x.otherwise()), bound);
			case Ir.Unary x -> closed(x.e(), bound);
			case Ir.Binary x -> allClosed(List.of(x.a(), x.b()), bound);
			case Ir.Range x -> allClosed(List.of(x.lo(), x.hi()), bound);
			case Ir.SubSeq x -> allClosed(List.of(x.s(), x.lo(), x.hi()), bound);
			case Ir.RecordLit x -> x.parts().stream().allMatch(p -> closed(p.value(), bound));
			case Ir.FieldRead x -> closed(x.t(), bound);
			case Ir.MapLit x -> allClosed(x.keys(), bound) && allClosed(x.values(), bound);
			case Ir.MapPut x -> allClosed(List.of(x.m(), x.k(), x.v()), bound);
			case Ir.Let x -> closedOver(x.value(), x.v(), x.body(), bound);
			case Ir.AnyOf x -> closedOver(x.s(), x.v(), x.body(), bound);
			case Ir.Filter x -> closedOver(x.s(), x.v(), x.body(), bound);
			case Ir.SetMap x -> closedOver(x.s(), x.v(), x.body(), bound);
			case Ir.FirstMatch x -> closedOver(x.s(), x.v(), x.body(), bound);
			case Ir.SortBy x -> closedOver(x.s(), x.v(), x.key(), bound);
		};
	}

	private static boolean allClosed(List<Ir.Expr> es, java.util.Set<String> bound) {
		return es.stream().allMatch(e -> closed(e, bound));
	}

	/** source outside the scope of v, body inside it. */
	private static boolean closedOver(Ir.Expr source, Ir.LocalRef v, Ir.Expr body, java.util.Set<String> bound) {
		java.util.Set<String> inner = new java.util.HashSet<>(bound);
		inner.add(v.name());
		return closed(source, bound) && closed(body, inner);
	}

	private Optional<Ir.TypeTag> type(Type t, String element) {
		if (t.isTypeOfInteger()) {
			return Optional.of(new Ir.IntT());
		}
		if (t.isTypeOfBoolean()) {
			return Optional.of(new Ir.BoolT());
		}
		if (t.isTypeOfString()) {
			return Optional.of(new Ir.StrT());
		}
		if (t.isTypeOfReal()) {
			refusals.refuse(RefusalCode.REAL_TYPE, element, "type Real of " + element);
			return Optional.empty();
		}
		if (t.isTypeOfEnum()) {
			refusals.refuse(RefusalCode.ENUM_TYPE, element, "enum type of " + element);
			return Optional.empty();
		}
		if (t.isTypeOfClass() && t instanceof MClass c) {
			return Optional.of(new Ir.ObjT(new ClassRef(c.name())));
		}
		if (t instanceof MapType mt) {
			return type(mt.keyType(), element).flatMap(k -> type(mt.valueType(), element).map(v -> new Ir.MapT(k, v)));
		}
		if (t instanceof TupleType tt) {
			List<Ir.Field<Ir.TypeTag>> parts = new ArrayList<>();
			for (TupleType.Part p : tt.getParts().values()) {
				Optional<Ir.TypeTag> one = type(p.type(), element);
				if (one.isEmpty()) {
					return Optional.empty();
				}
				parts.add(new Ir.Field<>(p.name(), one.get()));
			}
			return Optional.of(new Ir.TupleT(parts));
		}
		if ((t.isTypeOfSet() || t.isTypeOfSequence()) && t instanceof CollectionType c && c.elemType().isTypeOfInteger()) {
			return Optional.of(t.isTypeOfSet() ? new Ir.SetT(new Ir.IntT()) : new Ir.SeqT(new Ir.IntT()));
		}
		refusals.refuse(RefusalCode.UNKNOWN_TYPE, element, "type " + t.shortName() + " of " + element);
		return Optional.empty();
	}

	/** Row A7. */
	private List<Ir.AssocVar> associations() {
		List<MAssociation> all = new ArrayList<>(model.associations());
		all.sort(Comparator.comparing(MAssociation::name));
		List<Ir.AssocVar> out = new ArrayList<>();
		for (MAssociation a : all) {
			association(a).ifPresent(out::add);
		}
		return out;
	}

	private Optional<Ir.AssocVar> association(MAssociation a) {
		String name = a.name();
		List<MAssociationEnd> ends = a.associationEnds();
		boolean ok = true;
		if (a instanceof MAssociationClass) {
			refusals.refuse(RefusalCode.ASSOCIATION_CLASS, name, "association class " + name);
			return Optional.empty();
		}
		if (ends.size() != 2) {
			refusals.refuse(RefusalCode.NARY_ASSOCIATION, name, "association " + name + " with " + ends.size() + " ends");
			return Optional.empty();
		}
		if (a.hasQualifiedEnds()) {
			refusals.refuse(RefusalCode.QUALIFIER, name, "qualifier on association " + name);
			ok = false;
		}
		if (a.isOrdered() || ends.stream().anyMatch(MAssociationEnd::isOrdered)) {
			refusals.refuse(RefusalCode.ORDERED_END, name, "ordered end of association " + name);
			ok = false;
		}
		if (a.aggregationKind() != MAggregationKind.NONE
				|| ends.stream().anyMatch(e -> e.aggregationKind() != MAggregationKind.NONE)) {
			refusals.refuse(RefusalCode.AGGREGATION, name, "aggregation or composition " + name);
			ok = false;
		}
		if (a.isDerived() || ends.stream().anyMatch(MAssociationEnd::isDerived)) {
			refusals.refuse(RefusalCode.DERIVED_END, name, "derived end of association " + name);
			ok = false;
		}
		boolean constrained = !a.getSubsets().isEmpty() || !a.getRedefines().isEmpty() || a.isUnion()
				|| ends.stream().anyMatch(e -> !e.getSubsettedEnds().isEmpty() || !e.getRedefinedEnds().isEmpty()
						|| e.isUnion());
		if (constrained) {
			refusals.refuse(RefusalCode.END_CONSTRAINT, name, "subsets, redefines or union on association " + name);
			ok = false;
		}
		Optional<Ir.End> first = end(name, ends.get(0));
		Optional<Ir.End> second = end(name, ends.get(1));
		if (!ok || first.isEmpty() || second.isEmpty()) {
			return Optional.empty();
		}
		return Optional.of(new Ir.AssocVar(name, first.get(), second.get()));
	}

	private Optional<Ir.End> end(String assoc, MAssociationEnd e) {
		List<MMultiplicity.Range> ranges = e.multiplicity().getRanges();
		if (ranges.size() != 1) {
			refusals.refuse(RefusalCode.END_CONSTRAINT, assoc, "several multiplicity ranges on association " + assoc);
			return Optional.empty();
		}
		MMultiplicity.Range r = ranges.get(0);
		OptionalInt upper = r.getUpper() < 0 ? OptionalInt.empty() : OptionalInt.of(r.getUpper());
		return Optional.of(new Ir.End(e.name(), new ClassRef(e.cls().name()), new Ir.Multiplicity(r.getLower(), upper)));
	}

	/**
	 * The procedures that the body reaches through its calls, each lowered once, so a recursive call graph ends here
	 * and ModelAnalysis refuses it (2.9). An operation with a calls line is refused as a procedure (2.10).
	 */
	private List<Ir.Procedure> procedures(Ir.Body body) {
		Map<OpRef, Ir.Procedure> out = new java.util.LinkedHashMap<>();
		java.util.Deque<Ir.ProcCall> todo = new java.util.ArrayDeque<>(body.calls());
		while (!todo.isEmpty()) {
			OpRef callee = todo.pop().callee();
			if (out.containsKey(callee)) {
				continue;
			}
			MOperation op = model.getClass(callee.cls().name()).operation(callee.name(), true);
			if (settings.ops().get(callee) instanceof ConcurrentCalls) {
				refusals.refuse(RefusalCode.SETTING_TWO_ROLES, callee.toString(), "calls", "procedure");
			}
			List<String> params = new ArrayList<>();
			for (int i = 0; i < op.paramList().size(); i++) {
				params.add(op.paramList().varDecl(i).name());
			}
			String rule = org.tzi.use.uml.sys.soil.MProcessStep.checkProcedureBody(op.getStatement());
			if (rule != null) {
				refusals.refuse(RefusalCode.UNKNOWN_STATEMENT, callee.toString(), "the procedure " + callee + " (" + rule + ")");
			}
			List<Ir.Expr> pres = asserts(callee, op).stream().map(Ir.Assert::cond).toList();
			Ir.Procedure p = new Ir.Procedure(callee, params, pres, BodyLowering.lowerProcess(refusals, callee, op.getStatement()));
			out.put(callee, p);
			todo.addAll(p.body().calls());
		}
		return List.copyOf(out.values());
	}

	/** One CallStep per settings step. Other roles are refused or, with none, left alone: nothing can call them. */
	private Optional<Ir.Action> operation(MClass cls, MOperation op) {
		OpRef ref = opRef(cls, op);
		String element = ref.toString();
		if (!op.postConditions().isEmpty()) {
			refusals.refuse(RefusalCode.POSTCONDITION, element, "postcondition of " + element);
		}
		OpRole role = settings.ops().get(ref);
		if (role instanceof ConcurrentCalls cc && op.hasStatement()) {
			Map<String, Ir.Expr> params = new java.util.LinkedHashMap<>();
			for (var p : op.paramList()) {
				org.tzi.use.tla.api.FiniteDomain d = cc.params().get(p.name());
				if (d == null) {
					refusals.refuse(RefusalCode.UNKNOWN_MODEL_ELEMENT, element, "a parameter of call records with no domain: " + p.name() + " of " + element);
					return Optional.empty();
				}
				params.put(p.name(), new Ir.SetLit(d.values().stream().map(StateLowering::literal).toList()));
			}
			ExprLowering exprs = new ExprLowering(refusals, element);
			List<Ir.Expr> pres = new ArrayList<>();
			for (MPrePostCondition pre : op.preConditions()) {
				exprs.lower(pre.expression()).ifPresent(pres::add);
			}
			Ir.LabelRef end = cc.reuse() ? new Ir.LabelRef("Idle") : BodyLowering.DONE;
			return Optional.of(new Ir.CallRecords(ref, cc.records(), pres, params, BodyLowering.lowerSteps(refusals, ref, op.getStatement(), end)));
		}
		if (role instanceof ProcessBody && op.hasStatement()) {
			if (!op.preConditions().isEmpty() || op.paramList().size() > 0) {
				refusals.refuse(RefusalCode.UNKNOWN_MODEL_ELEMENT, element, "a precondition or a parameter of the process operation " + element
						+ " (no caller binds or checks them)");
				return Optional.empty();
			}
			Ir.Body body = BodyLowering.lowerProcess(refusals, ref, op.getStatement());
			return Optional.of(new Ir.Processes(ref, body, procedures(body)));
		}
		if (role instanceof ConcurrentCalls || role instanceof ProcessBody) {
			refusals.refuse(RefusalCode.UNKNOWN_MODEL_ELEMENT, element, "the " + role.getClass().getSimpleName() + " role of " + element);
			return Optional.empty();
		}
		if (!(role instanceof SettingsStep) || !op.hasStatement()) {
			if (op.hasStatement() && !settings.model().init().equals(Optional.of(ref))) {
				BodyLowering.refuseChoice(refusals, ref, op.getStatement());
			}
			return Optional.empty();
		}
		Map<String, Ir.Expr> params = new java.util.LinkedHashMap<>();
		for (var p : op.paramList()) {
			org.tzi.use.tla.api.FiniteDomain d = role instanceof SettingsStep step ? step.params().get(p.name()) : null;
			if (d == null) {
				d = basic(p.type()).map(b -> settings.model().domains().get(b)).orElse(null);
			}
			if (d == null && p.type().isTypeOfBoolean()) {
				// USE accepts an undefined Boolean argument, so the default domain holds Undef as an attribute does.
				params.put(p.name(), new Ir.SetLit(List.of(new Ir.BoolLit(false), new Ir.BoolLit(true), new Ir.UndefLit())));
				continue;
			}
			if (d == null) {
				refusals.refuse(RefusalCode.UNKNOWN_MODEL_ELEMENT, element, "a parameter of a settings step with no domain: " + p.name() + " of " + element);
				return Optional.empty();
			}
			params.put(p.name(), new Ir.SetLit(d.values().stream().map(StateLowering::literal).toList()));
		}
		ExprLowering exprs = new ExprLowering(refusals, element);
		List<Ir.Expr> pres = new ArrayList<>();
		for (MPrePostCondition pre : op.preConditions()) {
			exprs.lower(pre.expression()).ifPresent(pres::add);
		}
		return Optional.of(new Ir.CallStep(ref, pres, BodyLowering.lower(refusals, ref, op.getStatement()), params));
	}

	/** The basic type of a parameter, whose domain_T setting gives its values. */
	private static Optional<org.tzi.use.tla.api.BasicType> basic(Type t) {
		if (t.isTypeOfInteger()) {
			return Optional.of(org.tzi.use.tla.api.BasicType.INTEGER);
		}
		if (t.isTypeOfString()) {
			return Optional.of(org.tzi.use.tla.api.BasicType.STRING);
		}
		return t.isTypeOfBoolean() ? Optional.of(org.tzi.use.tla.api.BasicType.BOOLEAN) : Optional.empty();
	}

	private static Ir.Expr literal(Object v) {
		return switch (v) {
			case Boolean b -> new Ir.BoolLit(b);
			case String str -> new Ir.StrLit(str);
			default -> new Ir.IntLit(((Number) v).longValue());
		};
	}

	/** Rows A9 and A12: loaded invariants are invariants like the others. */
	private List<Ir.Invariant> invariants() {
		List<MClassInvariant> all = new ArrayList<>(model.classInvariants());
		all.sort(Comparator.comparingInt(MClassInvariant::getPositionInModel).thenComparing(MClassInvariant::qualifiedName));
		List<Ir.Invariant> out = new ArrayList<>();
		for (MClassInvariant inv : all) {
			String simple = inv.name().substring(inv.name().lastIndexOf(':') + 1);
			String element = inv.cls().name() + "::" + simple;
			refusals.enter(new org.tzi.use.tla.api.InvariantName(new ClassRef(inv.cls().name()), simple));
			boolean ok = true;
			if (!inv.isActive()) {
				refusals.refuse(RefusalCode.INACTIVE_INVARIANT, element, "inactive invariant " + element);
				ok = false;
			}
			if (inv.isNegated()) {
				refusals.refuse(RefusalCode.NEGATED_INVARIANT, element, "negated invariant " + element);
				ok = false;
			}
			if (inv.isExistential()) {
				refusals.refuse(RefusalCode.EXISTENTIAL_INVARIANT, element, "existential invariant " + element);
				ok = false;
			}
			Optional<Ir.Formula> body = new ExprLowering(refusals, element).formula(inv.bodyExpression());
			for (org.tzi.use.tla.api.OpRef process : body.map(StateLowering::processes).orElse(List.of())) {
				if (refusals.refused(process)) {
					refusals.refuse(RefusalCode.ENABLED_OF_REFUSED_STEP, element, process);
					ok = false;
				}
			}
			if (ok && body.isPresent()) {
				org.tzi.use.tla.api.InvariantSettings is = settings.invariants().get(element);
				List<Ir.LocalRef> vars = new ArrayList<>();
				if (inv.hasVar()) {
					inv.vars().forEach(v -> vars.add(new Ir.LocalRef(v.name())));
				} else {
					vars.add(new Ir.LocalRef("self"));
				}
				out.add(new Ir.Invariant(simple, new ClassRef(inv.cls().name()), vars, body.get(), is != null && is.at() == org.tzi.use.tla.api.At.QUIESCENT));
			}
			refusals.leave();
		}
		return out;
	}

	/** The processes whose ENABLED the formula reads, in order, without repeats. */
	private static List<org.tzi.use.tla.api.OpRef> processes(Ir.Formula f) {
		return switch (f) {
			case Ir.Holds h -> List.of();
			case Ir.EnabledOf en -> List.of(en.process());
			case Ir.Not n -> processes(n.f());
			case Ir.And a -> union(processes(a.a()), processes(a.b()));
			case Ir.Or o -> union(processes(o.a()), processes(o.b()));
			case Ir.Implies i -> union(processes(i.a()), processes(i.b()));
			case Ir.ForAllObj q -> processes(q.body());
			case Ir.ExistsObj q -> processes(q.body());
		};
	}

	private static List<org.tzi.use.tla.api.OpRef> union(List<org.tzi.use.tla.api.OpRef> a, List<org.tzi.use.tla.api.OpRef> b) {
		List<org.tzi.use.tla.api.OpRef> out = new ArrayList<>(a);
		b.stream().filter(x -> !out.contains(x)).forEach(out::add);
		return out;
	}

	/** Row A10. */
	private List<Ir.Constant> constants() {
		List<Ir.Constant> out = new ArrayList<>();
		for (Map.Entry<String, Type> c : model.constants().entrySet()) {
			Optional<Ir.TypeTag> type = type(c.getValue(), c.getKey());
			Value value = source.constants() instanceof Valued v ? v.values().get(c.getKey()) : null;
			if (type.isPresent()) {
				out.add(new Ir.Constant(c.getKey(), type.get(), value == null ? new Ir.UndefLit() : literal(value, c.getKey())));
			}
		}
		return out;
	}

	private Ir.Expr literal(Value v, String element) {
		return switch (v) {
			case IntegerValue i -> new Ir.IntLit(i.value());
			case BooleanValue b -> new Ir.BoolLit(b.value());
			case StringValue s -> new Ir.StrLit(s.value());
			case UndefinedValue u -> new Ir.UndefLit();
			case CollectionValue c -> {
				List<Ir.Expr> elements = new ArrayList<>();
				for (Value x : c) {
					elements.add(literal(x, element));
				}
				yield c instanceof SequenceValue ? new Ir.SeqLit(elements) : new Ir.SetLit(elements);
			}
			default -> {
				refusals.refuse(RefusalCode.UNKNOWN_TYPE, element, "value of constant " + element);
				yield new Ir.UndefLit();
			}
		};
	}

	/** Row A11. */
	private List<Ir.Assume> assumes() {
		List<Ir.Assume> out = new ArrayList<>();
		for (Map.Entry<String, Expression> a : model.assumptions().entrySet()) {
			new ExprLowering(refusals, a.getKey()).lower(a.getValue()).ifPresent(e -> out.add(new Ir.Assume(a.getKey(), e)));
		}
		return out;
	}
}
