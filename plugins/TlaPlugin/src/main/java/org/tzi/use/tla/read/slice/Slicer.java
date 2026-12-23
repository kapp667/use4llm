package org.tzi.use.tla.read.slice;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.ClassSettings;
import org.tzi.use.tla.api.Draft;
import org.tzi.use.tla.api.ElementKind;
import org.tzi.use.tla.api.ElementRef;
import org.tzi.use.tla.api.ElementStatus;
import org.tzi.use.tla.api.EmptySliceReason;
import org.tzi.use.tla.api.InitStatementRef;
import org.tzi.use.tla.api.InvariantName;
import org.tzi.use.tla.api.InvariantSettings;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.LoweringRefusal;
import org.tzi.use.tla.api.ModelSettings;
import org.tzi.use.tla.api.NonEmptyList;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.OmitReason;
import org.tzi.use.tla.api.Omitted;
import org.tzi.use.tla.api.OnElement;
import org.tzi.use.tla.api.OnModel;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.OpRole;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.PostconditionRef;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Removed;
import org.tzi.use.tla.api.RemovedByCode;
import org.tzi.use.tla.api.RemovedByDependency;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.Slice;
import org.tzi.use.tla.api.SliceEntry;
import org.tzi.use.tla.api.StateReduction;
import org.tzi.use.tla.api.TemporalProperty;
import org.tzi.use.tla.api.Translated;

/** Decides the slice after StateLowering, from the Draft alone. Reads no text and no USE object. */
public final class Slicer {
	private enum Effect {
		REMOVE, NOT_CHECKED, DEAD_DECLARATION
	}

	private record Row(Map<ElementKind, Effect> effects) {
	}

	private static final Map<RefusalCode, Row> TABLE = table();

	private Slicer() {
	}

	public static Outcome<LoweredModel> slice(Draft draft, Set<RefusalCode> disabled) {
		List<Refusal> all = draft.refusals().stream().map(LoweringRefusal::refusal).toList();
		Map<ElementRef, List<Refusal>> causes = new LinkedHashMap<>();
		Map<ElementRef, OmitReason> omitted = new HashMap<>();
		for (LoweringRefusal r : draft.refusals()) {
			if (!(r instanceof OnElement on)) {
				return refused(all);
			}
			Row row = TABLE.get(on.refusal().code());
			Effect effect = row == null ? null : row.effects().get(on.element().kind());
			if (effect == null) {
				return refused(all);
			}
			switch (effect) {
				case REMOVE -> causes.computeIfAbsent(on.element(), k -> new ArrayList<>()).add(on.refusal());
				case NOT_CHECKED -> omitted.put(on.element(), OmitReason.NOT_CHECKED);
				case DEAD_DECLARATION -> omitted.put(on.element(), OmitReason.DEAD_DECLARATION);
			}
		}
		Ir.Model m = draft.model();
		Map<OpRef, Ir.Body> bodies = bodies(m);
		References refs = new References(bodies, true);
		Map<ElementRef, Removed> removed = new LinkedHashMap<>();
		causes.forEach((e, cs) -> removed.put(e, new RemovedByCode(new NonEmptyList<>(cs.get(0), cs.subList(1, cs.size())))));
		walk(draft, new References(bodies, false), refs, removed);
		Settings s = draft.settings();
		for (TemporalProperty p : s.properties()) {
			Optional<ElementRef> hit = first(refs.of(p), removed);
			if (hit.isPresent()) {
				return refused(List.of(Refusal.of(RefusalCode.SETTING_READS_REMOVED, Site.of(hit.get().toString()), p, hit.get())));
			}
		}
		if (s.model().reduction().isPresent()) {
			StateReduction r = s.model().reduction().get();
			Optional<ElementRef> hit = first(refs.of(r), removed);
			if (hit.isPresent()) {
				return refused(List.of(Refusal.of(RefusalCode.SETTING_READS_REMOVED, Site.of(hit.get().toString()), r, hit.get())));
			}
		}
		if (m.refinement().isPresent()) {
			Optional<ElementRef> hit = first(refs.of(m.refinement().get()), removed);
			if (hit.isPresent()) {
				return refused(List.of(Refusal.of(RefusalCode.SETTING_READS_REMOVED, Site.of(hit.get().toString()), "refinement", hit.get())));
			}
		}
		Optional<OpRef> initOp = s.model().init();
		if (initOp.isPresent() && removed.containsKey(initOp.get())) {
			return empty(all, decided(draft, removed, omitted, List.of()), initOp.get().toString(), EmptySliceReason.INIT_OPERATION_REMOVED,
					"the init operation " + initOp.get() + " is removed");
		}
		List<SliceEntry> dropped = new ArrayList<>();
		Optional<Ir.InitCall> init = m.init();
		if (init.isPresent()) {
			Outcome<Ir.InitCall> projected = project(all, init.get(), refs, removed, dropped);
			if (projected instanceof Refused<Ir.InitCall> r) {
				return new Refused<>(r.refusals(), decided(draft, removed, omitted, dropped));
			}
			init = Optional.of(((Ok<Ir.InitCall>) projected).value());
		}
		List<Ir.Pool> pools = m.state().pools().stream().filter(p -> !removed.containsKey(p.cls())).toList();
		if (pools.isEmpty()) {
			return empty(all, decided(draft, removed, omitted, dropped), "-", EmptySliceReason.NO_CLASS, "the slice holds no class");
		}
		List<Ir.Action> actions = m.actions().stream().filter(a -> !removed.containsKey(owner(a))).toList();
		List<Ir.Invariant> invariants = m.invariants().stream().filter(i -> !removed.containsKey(name(i)) && !omitted.containsKey(name(i))).toList();
		List<Ir.Query> queries = m.queries().stream().filter(q -> !removed.containsKey(q.op())).toList();
		Ir.Model kept = new Ir.Model(m.useName(), m.constants(), m.assumes(), new Ir.StateShape(pools,
				m.state().attrs().stream().filter(a -> !removed.containsKey(a.attr())).toList(),
				m.state().assocs().stream().filter(a -> !removed.containsKey(new org.tzi.use.tla.api.AssocRef(a.name()))).toList()),
				init, actions, invariants, queries, m.refinement());
		Set<OpRef> notRun = notRun(draft, kept, refs, bodies, removed);
		Slice slice = new Slice(entries(draft, removed, omitted, notRun, dropped), removedSteps(draft, removed));
		return new Ok<>(new LoweredModel(kept, keptSettings(s, removed), slice));
	}

	/**
	 * The removed set: round 0 from the codes, then owners and references to a fixpoint. The direct references reach
	 * their fixpoint first, so each element names the element it reads, writes or calls. The transitive references then
	 * catch a call to an operation that is no element of the walk.
	 */
	private static void walk(Draft draft, References direct, References transitive, Map<ElementRef, Removed> removed) {
		boolean grew = true;
		while (grew) {
			grew = round(draft, direct, removed) || round(draft, transitive, removed);
		}
	}

	private static boolean round(Draft draft, References refs, Map<ElementRef, Removed> removed) {
		Ir.Model m = draft.model();
		boolean grew = false;
		for (ElementRef e : draft.elements()) {
			Optional<ElementRef> owner = ownerOf(e);
			if (!removed.containsKey(e) && owner.isPresent() && removed.containsKey(owner.get())) {
				removed.put(e, new RemovedByDependency(owner.get()));
				grew = true;
			}
		}
		List<Map.Entry<ElementRef, Refs>> kept = new ArrayList<>();
		m.state().attrs().forEach(a -> kept.add(Map.entry(a.attr(), refs.of(a))));
		m.state().assocs().forEach(a -> kept.add(Map.entry(new org.tzi.use.tla.api.AssocRef(a.name()), refs.of(a))));
		for (Ir.Action a : m.actions()) {
			if (!(a instanceof Ir.CreateStep)) {
				kept.add(Map.entry(owner(a), refs.of(a)));
			}
			if (a instanceof Ir.Processes p) {
				p.procedures().forEach(q -> kept.add(Map.entry(q.op(), refs.of(q))));
			}
		}
		m.invariants().forEach(i -> kept.add(Map.entry(name(i), refs.of(i))));
		m.queries().forEach(q -> kept.add(Map.entry(q.op(), refs.of(q))));
		for (Map.Entry<ElementRef, Refs> k : kept) {
			if (removed.containsKey(k.getKey())) {
				continue;
			}
			Optional<ElementRef> hit = first(k.getValue(), removed);
			if (hit.isPresent()) {
				removed.put(k.getKey(), new RemovedByDependency(hit.get()));
				grew = true;
			}
		}
		return grew;
	}

	/** The first removed element of the reference set: classes, attributes, associations, operations, each by name. */
	private static Optional<ElementRef> first(Refs r, Map<ElementRef, Removed> removed) {
		return Stream.of(sorted(r.classes()), sorted(r.attrs()), sorted(r.assocs()), sorted(r.ops()))
				.flatMap(List::stream).filter(removed::containsKey).findFirst();
	}

	private static <T extends ElementRef> List<ElementRef> sorted(Set<T> xs) {
		return xs.stream().map(ElementRef.class::cast).sorted(Comparator.comparing(ElementRef::toString)).toList();
	}

	private static Optional<ElementRef> ownerOf(ElementRef e) {
		return switch (e) {
			case Ir.AttrRef a -> Optional.of(a.cls());
			case OpRef o -> Optional.of(o.cls());
			case InvariantName i -> Optional.of(i.context());
			case PostconditionRef p -> Optional.of(p.op());
			default -> Optional.empty();
		};
	}

	private static ElementRef owner(Ir.Action a) {
		return switch (a) {
			case Ir.CreateStep c -> c.cls();
			case Ir.CallStep c -> c.op();
			case Ir.CallRecords c -> c.op();
			case Ir.Processes p -> p.op();
		};
	}

	private static InvariantName name(Ir.Invariant i) {
		return new InvariantName(i.context(), i.name());
	}

	private static Map<OpRef, Ir.Body> bodies(Ir.Model m) {
		Map<OpRef, Ir.Body> out = new HashMap<>();
		for (Ir.Action a : m.actions()) {
			switch (a) {
				case Ir.CreateStep c -> {
				}
				case Ir.CallStep c -> out.put(c.op(), c.body());
				case Ir.CallRecords c -> out.put(c.op(), c.body());
				case Ir.Processes p -> {
					out.put(p.op(), p.body());
					p.procedures().forEach(q -> out.put(q.op(), q.body()));
				}
			}
		}
		return out;
	}

	/**
	 * The init body without the top-level statements that write only removed state. A kept statement or an await that
	 * reads or writes removed state, or a local that only dropped statements assign, empties the slice.
	 */
	private static Outcome<Ir.InitCall> project(List<Refusal> all, Ir.InitCall init, References refs, Map<ElementRef, Removed> removed, List<SliceEntry> dropped) {
		List<Ir.Stmt> top = init.body().steps().stream().flatMap(st -> st.stmts().stream()).toList();
		Set<Integer> drop = new HashSet<>();
		Set<String> droppedLocals = new LinkedHashSet<>();
		Set<String> keptLocals = new HashSet<>();
		for (int i = 0; i < top.size(); i++) {
			Refs w = refs.writes(top.get(i));
			List<ElementRef> state = Stream.of(w.classes(), w.attrs(), w.assocs()).flatMap(Set::stream).map(ElementRef.class::cast).toList();
			if (!state.isEmpty() && state.stream().allMatch(removed::containsKey)) {
				drop.add(i);
				droppedLocals.addAll(w.locals());
				dropped.add(new SliceEntry(new InitStatementRef(init.op(), i), new RemovedByDependency(sorted(Set.copyOf(state)).get(0))));
			} else {
				keptLocals.addAll(w.locals());
			}
		}
		droppedLocals.removeAll(keptLocals);
		List<Ir.Step> steps = new ArrayList<>();
		int index = 0;
		for (Ir.Step st : init.body().steps()) {
			Optional<ElementRef> awaitHit = first(refs.of(st), removed);
			if (awaitHit.isPresent()) {
				return empty(all, Optional.empty(), init.op().toString(), EmptySliceReason.INIT_USES_REMOVED,
						"the await of init step " + st.label().name() + " reads " + awaitHit.get());
			}
			List<Ir.Stmt> keep = new ArrayList<>();
			for (Ir.Stmt x : st.stmts()) {
				if (!drop.contains(index)) {
					Refs r = refs.of(x);
					Refs w = refs.writes(x);
					Optional<ElementRef> hit = first(r, removed).or(() -> first(w, removed));
					Optional<String> local = Stream.concat(r.locals().stream(), w.locals().stream()).filter(droppedLocals::contains).findFirst();
					if (hit.isPresent() || local.isPresent()) {
						return empty(all, Optional.empty(), init.op().toString(), EmptySliceReason.INIT_USES_REMOVED, "init statement " + index + " of "
								+ init.op() + " uses " + hit.map(ElementRef::toString).orElseGet(local::get));
					}
					keep.add(x);
				}
				index++;
			}
			steps.add(new Ir.Step(st.label(), st.await(), keep));
		}
		return new Ok<>(new Ir.InitCall(init.op(), new Ir.Body(steps, init.body().locals())));
	}

	/** The operations with a SOIL body that no root of the kept model reaches. */
	private static Set<OpRef> notRun(Draft draft, Ir.Model kept, References refs, Map<OpRef, Ir.Body> bodies, Map<ElementRef, Removed> removed) {
		Set<OpRef> reached = new LinkedHashSet<>();
		List<OpRef> todo = new ArrayList<>();
		Settings s = draft.settings();
		for (Ir.Action a : kept.actions()) {
			if (owner(a) instanceof OpRef op) {
				todo.add(op);
			}
			todo.addAll(refs.of(a).ops());
		}
		s.model().init().ifPresent(todo::add);
		kept.init().ifPresent(i -> i.body().steps().forEach(st -> st.stmts().forEach(x -> todo.addAll(refs.of(x).ops()))));
		kept.invariants().forEach(i -> todo.addAll(refs.of(i).ops()));
		kept.queries().forEach(q -> todo.addAll(refs.of(q).ops()));
		s.properties().forEach(p -> todo.addAll(refs.of(p).ops()));
		s.model().reduction().ifPresent(r -> todo.addAll(refs.of(r).ops()));
		kept.refinement().ifPresent(r -> todo.addAll(refs.of(r).ops()));
		while (!todo.isEmpty()) {
			OpRef op = todo.remove(todo.size() - 1);
			if (reached.add(op)) {
				Ir.Body b = bodies.get(op);
				if (b != null) {
					b.calls().forEach(c -> todo.add(c.callee()));
				}
			}
		}
		Set<OpRef> out = new LinkedHashSet<>(draft.soilBodies());
		out.removeAll(reached);
		out.removeIf(removed::containsKey);
		return out;
	}

	private static List<SliceEntry> entries(Draft draft, Map<ElementRef, Removed> removed, Map<ElementRef, OmitReason> omitted,
			Set<OpRef> notRun, List<SliceEntry> dropped) {
		List<SliceEntry> out = new ArrayList<>();
		Optional<OpRef> init = draft.settings().model().init();
		for (ElementRef e : draft.elements()) {
			ElementStatus status;
			if (removed.containsKey(e)) {
				status = removed.get(e);
			} else if (omitted.containsKey(e)) {
				status = new Omitted(omitted.get(e));
			} else if (e instanceof OpRef op && notRun.contains(op)) {
				status = new Omitted(OmitReason.NOT_RUN);
			} else {
				status = new Translated();
			}
			out.add(new SliceEntry(e, status));
			if (init.isPresent() && e.equals(init.get())) {
				out.addAll(dropped);
			}
		}
		return out;
	}

	private static List<ElementRef> removedSteps(Draft draft, Map<ElementRef, Removed> removed) {
		Set<OpRef> steps = new HashSet<>(draft.soilBodies());
		for (Ir.Action a : draft.model().actions()) {
			if (owner(a) instanceof OpRef op) {
				steps.add(op);
			}
			if (a instanceof Ir.Processes p) {
				p.procedures().forEach(q -> steps.add(q.op()));
			}
		}
		return draft.elements().stream().filter(removed::containsKey)
				.filter(e -> e instanceof ClassRef || (e instanceof OpRef op && steps.contains(op))).toList();
	}

	private static Settings keptSettings(Settings s, Map<ElementRef, Removed> removed) {
		Map<ClassRef, ClassSettings> classes = new LinkedHashMap<>(s.classes());
		classes.keySet().removeIf(removed::containsKey);
		Map<OpRef, OpRole> ops = new LinkedHashMap<>(s.ops());
		ops.keySet().removeIf(removed::containsKey);
		Set<String> removedInvariants = new HashSet<>();
		removed.keySet().stream().filter(InvariantName.class::isInstance).map(InvariantName.class::cast)
				.forEach(i -> {
					removedInvariants.add(i.toString());
					removedInvariants.add(i.name());
				});
		Map<String, InvariantSettings> invariants = new LinkedHashMap<>(s.invariants());
		invariants.keySet().removeIf(removedInvariants::contains);
		ModelSettings model = s.model();
		return new Settings(model, classes, ops, invariants, s.properties(), s.otherAnnotations());
	}

	/**
	 * EMPTY_SLICE, then every lowering refusal, so that the reader sees why each element left the slice, with the
	 * status of every element when the caller has decided them.
	 */
	private static <T> Outcome<T> empty(List<Refusal> all, Optional<Slice> slice, String site, EmptySliceReason reason, String detail) {
		List<Refusal> out = new ArrayList<>();
		out.add(Refusal.of(RefusalCode.EMPTY_SLICE, Site.of(site), reason + ", " + detail));
		out.addAll(all);
		return new Refused<>(new NonEmptyList<>(out.get(0), out.subList(1, out.size())), slice);
	}

	/** The statuses of a slice that runs nothing: no kept element is reached, so no operation is marked NOT_RUN. */
	private static Optional<Slice> decided(Draft draft, Map<ElementRef, Removed> removed, Map<ElementRef, OmitReason> omitted,
			List<SliceEntry> dropped) {
		return Optional.of(new Slice(entries(draft, removed, omitted, Set.of(), dropped), removedSteps(draft, removed)));
	}

	private static <T> Outcome<T> refused(List<Refusal> all) {
		return new Refused<>(new NonEmptyList<>(all.get(0), all.subList(1, all.size())));
	}

	private static Map<RefusalCode, Row> table() {
		Map<RefusalCode, Row> t = new EnumMap<>(RefusalCode.class);
		put(t, Map.of(ElementKind.TYPE, Effect.DEAD_DECLARATION), RefusalCode.DATA_TYPE, RefusalCode.SIGNAL);
		put(t, Map.of(ElementKind.TYPE, Effect.DEAD_DECLARATION, ElementKind.ATTRIBUTE, Effect.REMOVE), RefusalCode.ENUM_TYPE);
		put(t, Map.of(ElementKind.OPERATION, Effect.REMOVE), RefusalCode.POSTCONDITION, RefusalCode.FOR_LOOP, RefusalCode.NESTED_BLOCK,
				RefusalCode.AWAIT_IN_NESTED_BLOCK, RefusalCode.AWAIT_NOT_FIRST, RefusalCode.CHOICE_OUTSIDE_PROCESS, RefusalCode.OUTPUT_STATEMENT,
				RefusalCode.UNLABELLED_WHILE, RefusalCode.UNLABELLED_WHILE_AWAIT, RefusalCode.UNKNOWN_STATEMENT, RefusalCode.PROCEDURE_RESULT);
		put(t, Map.of(ElementKind.INVARIANT, Effect.NOT_CHECKED), RefusalCode.INACTIVE_INVARIANT, RefusalCode.NEGATED_INVARIANT,
				RefusalCode.EXISTENTIAL_INVARIANT);
		put(t, Map.of(ElementKind.CLASS, Effect.REMOVE), RefusalCode.GENERALIZATION, RefusalCode.ABSTRACT_CLASS, RefusalCode.STATE_MACHINE);
		put(t, Map.of(ElementKind.CLASS, Effect.REMOVE, ElementKind.OPERATION, Effect.REMOVE), RefusalCode.UNKNOWN_MODEL_ELEMENT);
		put(t, Map.of(ElementKind.ATTRIBUTE, Effect.REMOVE), RefusalCode.DERIVED_ATTRIBUTE, RefusalCode.INIT_READS_STATE, RefusalCode.UNKNOWN_TYPE);
		put(t, Map.of(ElementKind.ATTRIBUTE, Effect.REMOVE, ElementKind.OPERATION, Effect.REMOVE, ElementKind.INVARIANT, Effect.REMOVE),
				RefusalCode.REAL_TYPE, RefusalCode.BARE_POW, RefusalCode.SORT_STRING_KEY, RefusalCode.UNKNOWN_OPERATION,
				RefusalCode.UNKNOWN_EXPRESSION, RefusalCode.ENABLED_OUTSIDE_INVARIANT);
		put(t, Map.of(ElementKind.ASSOCIATION, Effect.REMOVE), RefusalCode.ASSOCIATION_CLASS, RefusalCode.NARY_ASSOCIATION, RefusalCode.QUALIFIER,
				RefusalCode.ORDERED_END, RefusalCode.AGGREGATION, RefusalCode.DERIVED_END, RefusalCode.END_CONSTRAINT);
		put(t, Map.of(ElementKind.INVARIANT, Effect.REMOVE), RefusalCode.ENABLED_OF_REFUSED_STEP);
		return Map.copyOf(t);
	}

	private static void put(Map<RefusalCode, Row> t, Map<ElementKind, Effect> effects, RefusalCode... codes) {
		for (RefusalCode c : codes) {
			t.put(c, new Row(Map.copyOf(effects)));
		}
	}
}
