package org.tzi.use.tla.core;

import java.util.ArrayList;
import java.util.List;
import org.tzi.use.tla.api.BasicType;
import org.tzi.use.tla.api.ConcurrentCalls;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.ProcessBody;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SettingsStep;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.InfinitelyOften;
import org.tzi.use.tla.api.At;
import org.tzi.use.tla.api.ActionConstraint;
import org.tzi.use.tla.api.View;

/** The whole-model rules of U3: a setting that a later unit lowers, and a body shape that U3 does not emit. */
final class ModelAnalysis {
	private ModelAnalysis() {
	}

	static List<Refusal> check(LoweredModel in) {
		List<Refusal> out = new ArrayList<>();
		var settings = in.settings();
		String model = in.model().useName();
		settings.model().reduction().ifPresent(r -> {
			String name = r instanceof View ? "view" : r instanceof ActionConstraint ? "actionConstraint" : "stateConstraint";
			out.add(later(model, name));
		});
		settings.model().bounds().keySet().forEach(t -> out.add(later(model, "bound_" + typeName(t))));
		settings.properties().stream().filter(p -> p instanceof InfinitelyOften).forEach(p -> out.add(later(model, "property=infinitelyOften")));
		settings.classes().forEach((cls, cs) -> {
			if (cs.symmetry()) {
				out.add(later(cls.name(), "symmetry"));
			}
		});
		settings.ops().forEach((op, role) -> {
			if (role instanceof SettingsStep s) {
				if (!s.params().isEmpty()) {
					out.add(later(op.toString(), "param"));
				}
			} else if (role instanceof ProcessBody && settings.model().init().isEmpty()) {
				out.add(Refusal.of(RefusalCode.PROCESS_WITHOUT_INIT, Site.of(op.toString()), "a process operation in a model with no init operation (the process set is the instances of "
						+ op.cls().name() + " in the initial state, so the model needs an init operation)"));
			}
		});
		settings.invariants().forEach((inv, s) -> {
			if (s.at() == At.QUIESCENT && settings.ops().values().stream().noneMatch(r -> r instanceof ConcurrentCalls)) {
				out.add(later(inv, "at=quiescent"));
			}
		});
		for (Ir.Action a : in.model().actions()) {
			if (a instanceof Ir.CallStep c) {
				checkBody(c.op(), c.body(), out);
			}
		}
		in.model().init().ifPresent(i -> checkBody(i.op(), i.body(), out));
		lateCreation(in.model(), out);
		recursion(in.model(), out);
		refinement(in.model(), out);
		return out;
	}

	/**
	 * Under refines atomic, USE checks process steps only (2.13, and 2.15 for a body of several steps), and the atomic
	 * reading runs a process body as one straight step (2.12).
	 */
	private static void refinement(Ir.Model m, List<Refusal> out) {
		if (m.refinement().isEmpty()) {
			return;
		}
		for (Ir.Action a : m.actions()) {
			switch (a) {
				case Ir.CallStep c -> out.add(nonProcess(c.op().toString(), "the settings step " + c.op()));
				case Ir.CallRecords r -> out.add(nonProcess(r.op().toString(), "the settings step " + r.op()));
				case Ir.CreateStep c -> out.add(nonProcess(c.cls().name(), "the creation step of class " + c.cls().name()));
				case Ir.Processes p -> {
					if (!p.procedures().isEmpty() || !straight(p.body())) {
						out.add(Refusal.of(RefusalCode.UNKNOWN_STATEMENT, Site.of(p.op().toString()), "the atomic reading of " + p.op()
								+ " under refines atomic (a procedure call, either, with, a goto other than to the next label, or an await after the first label)"));
					}
				}
			}
		}
	}

	private static Refusal nonProcess(String element, String what) {
		return Refusal.of(RefusalCode.REFINES_NON_PROCESS_STEP, Site.of(element), what + " under refines atomic (the atomic reading covers process steps only)");
	}

	/** Each step after the first has no await, and ends, if at all, with a goto to the next label (Done after the last). */
	private static boolean straight(Ir.Body body) {
		List<Ir.Step> steps = body.steps();
		for (int i = 0; i < steps.size(); i++) {
			Ir.Step step = steps.get(i);
			List<Ir.Stmt> stmts = step.stmts();
			String next = i + 1 < steps.size() ? steps.get(i + 1).label().name() : "Done";
			boolean jump = !stmts.isEmpty() && stmts.get(stmts.size() - 1) instanceof Ir.Goto g && g.target().name().equals(next);
			if ((i > 0 && step.await().isPresent()) || !plain(jump ? stmts.subList(0, stmts.size() - 1) : stmts)) {
				return false;
			}
		}
		return true;
	}

	private static boolean plain(List<Ir.Stmt> stmts) {
		for (Ir.Stmt s : stmts) {
			if (s instanceof Ir.Goto || s instanceof Ir.Either || s instanceof Ir.With || s instanceof Ir.ProcCall
					|| (s instanceof Ir.If f && !(plain(f.then()) && plain(f.otherwise())))) {
				return false;
			}
		}
		return true;
	}

	private static void checkBody(OpRef op, Ir.Body body, List<Refusal> out) {
		if (body.steps().size() != 1 || body.steps().get(0).await().isPresent()) {
			out.add(later(op.toString(), "a body with more than one step or an await"));
		}
	}

	/** The process set is the objects of a process class in the initial state: only the init operation creates them (2.1, 2.2). */
	private static void lateCreation(Ir.Model m, List<Refusal> out) {
		java.util.Set<String> procs = new java.util.TreeSet<>();
		m.actions().forEach(a -> {
			if (a instanceof Ir.Processes p) {
				procs.add(p.op().cls().name());
			}
		});
		for (Ir.Action a : m.actions()) {
			switch (a) {
				case Ir.CreateStep c when procs.contains(c.cls().name()) -> out.add(late(c.cls().name(), "the environment step that creates", c.cls().name()));
				case Ir.CallStep c -> creates(c.body(), procs).ifPresent(cls -> out.add(late(c.op().toString(), "a step that can create", cls)));
				case Ir.CallRecords c -> creates(c.body(), procs).ifPresent(cls -> out.add(late(c.op().toString(), "a step that can create", cls)));
				case Ir.Processes c -> {
					creates(c.body(), procs).ifPresent(cls -> out.add(late(c.op().toString(), "a step that can create", cls)));
					c.procedures().forEach(p -> creates(p.body(), procs).ifPresent(cls -> out.add(late(p.op().toString(), "a step that can create", cls))));
				}
				default -> {
				}
			}
		}
	}

	/** A procedure that can call itself, directly or through others, is refused: its frame and stack are not translated. */
	private static void recursion(Ir.Model m, List<Refusal> out) {
		java.util.Set<OpRef> refused = new java.util.TreeSet<>(java.util.Comparator.comparing(OpRef::toString));
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.Processes p) {
				java.util.Map<OpRef, Ir.Procedure> byOp = new java.util.HashMap<>();
				p.procedures().forEach(q -> byOp.put(q.op(), q));
				for (Ir.Procedure q : p.procedures()) {
					if (reaches(byOp, q.op(), q.op(), new java.util.HashSet<>()) && refused.add(q.op())) {
						out.add(Refusal.of(RefusalCode.RECURSIVE_PROCEDURE, Site.of(q.op().toString()), "a recursive procedure, " + q.op()
								+ " (a procedure that can call itself)"));
					}
					if (q.body().steps().stream().anyMatch(s -> tailCall(s.stmts())) && refused.add(q.op())) {
						out.add(Refusal.of(RefusalCode.UNKNOWN_STATEMENT, Site.of(q.op().toString()), "a call that ends the body of the procedure "
								+ q.op() + " (a tail call)"));
					}
				}
			}
		}
	}

	/** A call followed by the Goto to Done ends the procedure: its return point would end the process. */
	private static boolean tailCall(List<Ir.Stmt> stmts) {
		for (int i = 0; i < stmts.size(); i++) {
			boolean found = switch (stmts.get(i)) {
				case Ir.ProcCall c -> i + 1 < stmts.size() && stmts.get(i + 1) instanceof Ir.Goto g && g.target().name().equals("Done");
				case Ir.If f -> tailCall(f.then()) || tailCall(f.otherwise());
				case Ir.Either e -> e.branches().stream().anyMatch(b -> tailCall(stmts(b.stmts())));
				case Ir.With w -> tailCall(stmts(w.stmts()));
				default -> false;
			};
			if (found) {
				return true;
			}
		}
		return false;
	}

	private static List<Ir.Stmt> stmts(List<?> xs) {
		return xs.stream().filter(Ir.Stmt.class::isInstance).map(Ir.Stmt.class::cast).toList();
	}

	private static boolean reaches(java.util.Map<OpRef, Ir.Procedure> byOp, OpRef from, OpRef target, java.util.Set<OpRef> seen) {
		for (Ir.ProcCall c : byOp.get(from).body().calls()) {
			if (c.callee().equals(target) || (seen.add(c.callee()) && byOp.containsKey(c.callee()) && reaches(byOp, c.callee(), target, seen))) {
				return true;
			}
		}
		return false;
	}

	private static Refusal late(String element, String what, String cls) {
		return Refusal.of(RefusalCode.LATE_PROCESS_CREATION, Site.of(element), what + " an instance of the process class " + cls
				+ " (the process set is fixed in the initial state)");
	}

	private static java.util.Optional<String> creates(Ir.Body body, java.util.Set<String> procs) {
		for (Ir.Step s : body.steps()) {
			java.util.Optional<String> found = creates(s.stmts(), procs);
			if (found.isPresent()) {
				return found;
			}
		}
		return java.util.Optional.empty();
	}

	private static java.util.Optional<String> creates(List<Ir.Stmt> stmts, java.util.Set<String> procs) {
		for (Ir.Stmt s : stmts) {
			if (s instanceof Ir.Create c && procs.contains(c.cls().name())) {
				return java.util.Optional.of(c.cls().name());
			}
			if (s instanceof Ir.If i) {
				java.util.Optional<String> found = creates(i.then(), procs).or(() -> creates(i.otherwise(), procs));
				if (found.isPresent()) {
					return found;
				}
			}
		}
		return java.util.Optional.empty();
	}

	private static Refusal later(String element, String setting) {
		return Refusal.of(RefusalCode.UNKNOWN_MODEL_ELEMENT, Site.of(element), "setting '" + setting + "' of " + element);
	}

	private static String typeName(BasicType t) {
		return switch (t) {
			case INTEGER -> "Integer";
			case STRING -> "String";
			case BOOLEAN -> "Boolean";
		};
	}
}
