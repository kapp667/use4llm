package org.tzi.use.tla.core;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.PluginError;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.api.ModuleName;
import org.tzi.use.tla.api.Ok;

/**
 * Writes the TLA+ module and the cfg of a program. Every operator is one line and every compound subexpression is
 * in parentheses. A body is written in continuation form: each statement binds its new values with LET and the rest
 * of the body follows, so no variable is primed twice on one path.
 */
final class Emitter {
	/** The two parts of a text that in() wrote: its definitions and its body. */
	private record Bound(String lets, String body) {
	}

	/** The texts that in() wrote, each with its parts. */
	private final Map<String, Bound> bindings = new HashMap<>();

	/** A name that the emitter makes for a value of a body is already the name of a top-level element. */
	static final class Clash extends RuntimeException {
		private static final long serialVersionUID = 1L;
		private final String ident;
		private final String other;

		Clash(String ident, String other) {
			super(ident);
			this.ident = ident;
			this.other = other;
		}

		String ident() {
			return ident;
		}

		String other() {
			return other;
		}
	}

	/** A name, a number, or a name with indexes, in parentheses or not: a text whose size does not depend on a nested operand. */
	private static final java.util.regex.Pattern ATOM = java.util.regex.Pattern.compile("\\(*-?\\w+(\\[\\w+\\])*\\)*");

	private record Loc(String text, boolean undef) {
	}

	/** The values of the state variables and of the locals at one point of a path. */
	private static final class St {
		final Map<String, String> cur = new HashMap<>();
		final Map<String, List<String>> elems = new HashMap<>();
		final Map<String, Loc> locals = new HashMap<>();
		final Map<String, Integer> ver = new HashMap<>();
		final Set<String> written = new LinkedHashSet<>();

		St copy() {
			St c = new St();
			c.cur.putAll(cur);
			elems.forEach((k, v) -> c.elems.put(k, new ArrayList<>(v)));
			c.locals.putAll(locals);
			c.ver.putAll(ver);
			c.written.addAll(written);
			return c;
		}
	}

	/** closed: the initial state, where every value is a literal and nothing is primed. op names the body in messages. */
	/** rec: the name prefix of the call records that run the body, null outside one. */
	/** frame: the name prefix of the body's local variables. proc: the procedure that the body is, or null. */
	private record Ctx(boolean closed, String op, String rec, String frame, Ir.Procedure proc) {
		Ctx(boolean closed, String op) {
			this(closed, op, null);
		}

		Ctx(boolean closed, String op, String rec) {
			this(closed, op, rec, rec, null);
		}
	}

	private final Ir.Model m;
	private final Names names;
	/** The procedures of the processes, by operation. */
	private final Map<org.tzi.use.tla.api.OpRef, Ir.Procedure> procs = new HashMap<>();
	private final List<String> vars = new ArrayList<>();
	private final List<String> nextNames = new ArrayList<>();
	/** The Next disjunct of each call step with a parameter: its step operator over the pool and the domains. */
	private final java.util.Map<org.tzi.use.tla.api.OpRef, String> stepRefs = new java.util.HashMap<>();
	private final java.util.Map<String, org.tzi.use.tla.api.ElementRef> sources = new java.util.HashMap<>();
	private final Map<String, Integer> poolSize = new HashMap<>();
	private final Map<String, List<Ir.AttrVar>> attrsOf = new HashMap<>();
	private final Set<String> setVars = new LinkedHashSet<>();
	private final Map<org.tzi.use.tla.api.OpRef, List<String>> stateOf = new HashMap<>();
	/** The operators whose evaluation can stop TLC where USE's evaluator stops too. */
	private final Set<String> stopping = new LinkedHashSet<>(List.of("PowersetGuard", "FunctionsGuard"));
	/** True for the emitter of the atomic module, whose variables are the state of the model only. */
	private final boolean atomic;

	/** atomic: the emitter of the atomic module, whose variables are the state of the model only. */
	private Emitter(Program p, boolean atomic) {
		this.atomic = atomic;
		this.m = p.model().ir();
		this.names = p.model().names();
		for (Ir.Pool pool : m.state().pools()) {
			vars.add(pool.cls().name());
			setVars.add(pool.cls().name());
			poolSize.put(pool.cls().name(), pool.size().value());
			attrsOf.put(pool.cls().name(), new ArrayList<>());
		}
		for (Ir.AttrVar a : m.state().attrs()) {
			vars.add(Names.attr(a.attr()));
			attrsOf.computeIfAbsent(a.attr().cls().name(), k -> new ArrayList<>()).add(a);
		}
		for (Ir.AssocVar a : m.state().assocs()) {
			vars.add(a.name());
			setVars.add(a.name());
		}
		for (Ir.Action a : atomic ? List.<Ir.Action>of() : m.actions()) {
			if (a instanceof Ir.CallRecords r) {
				vars.add(pcVar(r));
				vars.add(selfVar(r));
				frames(r).forEach(n -> vars.add(base(r) + "_" + n));
			}
			if (a instanceof Ir.Processes pr) {
				vars.add(base(pr.op()) + "_pc");
				frames(pr.body()).forEach(n -> vars.add(base(pr.op()) + "_" + n));
				if (!pr.procedures().isEmpty()) {
					vars.add(base(pr.op()) + "_stack");
				}
				for (Ir.Procedure q : pr.procedures()) {
					procs.put(q.op(), q);
					frames(q).forEach(n -> vars.add(base(pr.op()) + "_" + base(q.op()) + "_" + n));
				}
			}
		}
	}

	/** The receiver, the parameters and the locals of a procedure, each a frame variable [pool -> value] per process. */
	private static Set<String> frames(Ir.Procedure q) {
		Set<String> out = new java.util.TreeSet<>(q.params());
		out.add("self");
		q.body().steps().forEach(s -> locals(s.stmts(), out));
		return out;
	}

	/** The locals of a process, each a frame variable [pool -> value]. */
	private static Set<String> frames(Ir.Body body) {
		Set<String> out = new java.util.TreeSet<>();
		body.steps().forEach(s -> locals(s.stmts(), out));
		return out;
	}

	private static String base(org.tzi.use.tla.api.OpRef op) {
		return Names.call(op.cls().name(), op.name());
	}

	/**
	 * One action per step of a process, keyed by its object r, and their disjunction. Each process starts at the first
	 * step's label; a pool value that is no object of the class never steps.
	 */
	private void processes(StringBuilder s, Ir.Processes p, List<String> actionNames) {
		String b = base(p.op());
		String cls = p.op().cls().name();
		List<String> stepNames = new ArrayList<>();
		for (Ir.Step step : p.body().steps()) {
			String n = b + "_" + step.label().name();
			stepNames.add(n + "(r)");
			sources.put(n, p.op());
			St st = base();
			st.locals.put("self", new Loc("r", false));
			declare(p.body(), st);
			for (String f : frames(p.body())) {
				st.locals.put(f, new Loc(b + "_" + f + "[r]", true));
			}
			String await = step.await().map(e -> truth(e, st) + " /\\ ").orElse("");
			s.append(n).append("(r) == (r \\in ").append(cls).append(") /\\ (").append(b).append("_pc[r] = ").append(quote(step.label().name()))
					.append(") /\\ (").append(await).append(run(step.stmts(), st, new Ctx(false, p.op().toString(), b))).append(")\n");
		}
		for (Ir.Procedure q : p.procedures()) {
			String qb = b + "_" + base(q.op());
			for (Ir.Step step : q.body().steps()) {
				String n = b + "_" + step.label().name();
				stepNames.add(n + "(r)");
				sources.put(n, p.op());
				St st = base();
				st.locals.put("self", new Loc(qb + "_self[r]", false));
				declare(q.body(), st);
				for (String f : frames(q)) {
					if (!f.equals("self")) {
						st.locals.put(f, new Loc(qb + "_" + f + "[r]", true));
					}
				}
				String await = step.await().map(e -> truth(e, st) + " /\\ ").orElse("");
				s.append(n).append("(r) == (r \\in ").append(cls).append(") /\\ (").append(b).append("_pc[r] = ").append(quote(step.label().name()))
						.append(") /\\ (").append(await).append(run(step.stmts(), st, new Ctx(false, q.op().toString(), b, qb, q))).append(")\n");
			}
		}
		s.append(b).append("(r) == ").append(String.join(" \\/ ", stepNames)).append('\n');
		s.append(b).append("_next == \\E r \\in ").append(cls).append(" : ").append(b).append("(r)\n");
		actionNames.add(b + "_next");
		nextNames.add(b);
		sources.put(b, p.op());
		sources.put(b + "_next", p.op());
	}

	/** The parameters and locals of a call record, each a frame variable [1..N -> value]. */
	private static Set<String> frames(Ir.CallRecords r) {
		Set<String> out = new java.util.TreeSet<>(r.params().keySet());
		r.body().steps().forEach(s -> locals(s.stmts(), out));
		return out;
	}

	private static void locals(List<Ir.Stmt> stmts, Set<String> out) {
		for (Ir.Stmt s : stmts) {
			if (s instanceof Ir.AssignLocal a) {
				out.add(a.v().name());
			} else if (s instanceof Ir.Create cr) {
				out.add(cr.target().name());
			} else if (s instanceof Ir.If i) {
				locals(i.then(), out);
				locals(i.otherwise(), out);
			} else if (s instanceof Ir.Either e) {
				e.branches().forEach(b -> locals(b.stmts(), out));
			} else if (s instanceof Ir.With w) {
				locals(w.stmts(), out);
			}
		}
	}

	/** Every call record is idle or done. */
	private String quiescent() {
		List<String> parts = new ArrayList<>();
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.CallRecords r) {
				parts.add("(\\A r \\in " + records(r) + " : " + pcVar(r) + "[r] \\in {\"Idle\", \"Done\"})");
			}
		}
		return parts.isEmpty() ? "TRUE" : String.join(" /\\ ", parts);
	}

	private static String base(Ir.CallRecords r) {
		return Names.call(r.op().cls().name(), r.op().name());
	}

	/** The program counter of each call record: Idle before the call, a step label, or Done. */
	private static String pcVar(Ir.CallRecords r) {
		return base(r) + "_pc";
	}

	/** The object each call record runs on, Undef before the call. */
	private static String selfVar(Ir.CallRecords r) {
		return base(r) + "_self";
	}

	private static String records(Ir.CallRecords r) {
		return "1.." + r.records();
	}

	/** One action per step, and the disjunction of them for one record r. The first step starts the call. */
	private void callRecords(StringBuilder s, Ir.CallRecords r, List<String> actionNames) {
		List<String> stepNames = new ArrayList<>();
		String ctxName = r.op().toString();
		boolean first = true;
		for (Ir.Step step : r.body().steps()) {
			String n = base(r) + "_" + step.label().name();
			stepNames.add(n + "(r)");
			sources.put(n, r.op());
			St st = base();
			st.locals.put("self", new Loc("self", false));
			declare(r.body(), st);
			for (String f : frames(r)) {
				st.locals.put(f, new Loc(base(r) + "_" + f + "[r]", !r.params().containsKey(f)));
			}
			List<String> parts = new ArrayList<>();
			String body;
			if (first) {
				st.written.add(selfVar(r));
				st.cur.put(selfVar(r), "[" + selfVar(r) + " EXCEPT ![r] = self]");
				StringBuilder bound = new StringBuilder();
				for (String p : new java.util.TreeSet<>(r.params().keySet())) {
					String fv = base(r) + "_" + p;
					st.written.add(fv);
					st.cur.put(fv, "[" + fv + " EXCEPT ![r] = " + p + "]");
					st.locals.put(p, new Loc(p, false));
					bound.append("\\E ").append(p).append(" \\in ").append(ex(r.params().get(p), st)).append(" : ");
				}
				frames(r).stream().filter(f -> !r.params().containsKey(f)).forEach(f -> {
					String fv = base(r) + "_" + f;
					st.written.add(fv);
					st.cur.put(fv, "[" + fv + " EXCEPT ![r] = Undef]");
					st.locals.put(f, new Loc("Undef", true));
				});
				List<String> inner = new ArrayList<>();
				for (Ir.Expr pre : r.pres()) {
					inner.add(truth(pre, st));
				}
				inner.add(run(step.stmts(), st, new Ctx(false, ctxName, base(r))));
				parts.add("(" + pcVar(r) + "[r] = \"Idle\")");
				body = "\\E self \\in " + r.op().cls().name() + " : " + bound + "(" + String.join(" /\\ ", inner) + ")";
			} else {
				parts.add("(" + pcVar(r) + "[r] = " + quote(step.label().name()) + ")");
				String await = step.await().map(e -> truth(e, st) + " /\\ ").orElse("");
				body = "LET self == " + selfVar(r) + "[r] IN (" + await + run(step.stmts(), st, new Ctx(false, ctxName, base(r))) + ")";
			}
			parts.add(body);
			s.append(n).append("(r) == ").append(String.join(" /\\ ", parts)).append('\n');
			first = false;
		}
		s.append(base(r)).append("(r) == ").append(String.join(" \\/ ", stepNames)).append('\n');
		s.append(base(r)).append("_next == \\E r \\in ").append(records(r)).append(" : ").append(base(r)).append("(r)\n");
		actionNames.add(base(r) + "_next");
		nextNames.add(base(r));
		sources.put(base(r), r.op());
		sources.put(base(r) + "_next", r.op());
	}

	static GeneratedSpec emit(Program p) {
		Emitter e = new Emitter(p, false);
		String cfg = e.cfg(p.plan());
		String body = sliceComment(p.slice()) + e.module(p);
		Optional<String> atomicBody = p.model().ir().refinement().map(r -> new Emitter(p, true).atomicModule(p));
		String digest = sha256(body + atomicBody.orElse("") + cfg);
		String name = p.model().ir().useName();
		String text = "---- MODULE " + name + " ----\n\\* generated by the USE TLA+ plugin; model " + name + "; digest " + digest + "\n" + body;
		ModuleName moduleName = ((Ok<ModuleName>) ModuleName.of(name)).value();
		Optional<Module> atomic = atomicBody.map(b -> new Module(((Ok<ModuleName>) ModuleName.of(atomicName(name))).value(),
				"---- MODULE " + atomicName(name) + " ----\n\\* generated by the USE TLA+ plugin; model " + name + "; digest " + digest + "\n" + b));
		return new GeneratedSpec(new Module(moduleName, text), atomic, cfg, e.nextNames, e.sources);
	}

	static String sliceComment(org.tzi.use.tla.api.Slice slice) {
		return "\\* slice " + slice.text() + "\n";
	}

	/** The module of the atomic reading of a model with refines atomic. */
	private static String atomicName(String useName) {
		return useName + "Atomic";
	}

	/**
	 * The atomic reading, as USE's refinement check runs it: each process body is one step of its object, labels
	 * ignored, from the state before the step. Locals and program counters are no variables of it. Init is not part of
	 * Spec, because USE checks the steps of a run and not its initial state.
	 */
	private String atomicModule(Program p) {
		StringBuilder s = new StringBuilder();
		constantsAndPrelude(p, s);
		s.append("VARIABLES ").append(String.join(", ", vars)).append('\n');
		s.append("vars == <<").append(String.join(", ", vars)).append(">>\n");
		List<String> next = new ArrayList<>();
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.Processes pr) {
				St st = base();
				st.locals.put("self", new Loc("self", false));
				declare(pr.body(), st);
				List<Ir.Stmt> all = new ArrayList<>();
				pr.body().steps().forEach(step -> all.addAll(step.stmts()));
				String await = pr.body().steps().get(0).await().map(x -> truth(x, st) + " /\\ ").orElse("");
				String n = base(pr.op());
				s.append(n).append("(self) == (").append(await).append(run(all, st, new Ctx(false, pr.op().toString()))).append(")\n");
				next.add("(\\E self \\in " + pr.op().cls().name() + " : " + n + "(self))");
			}
		}
		s.append("Next == ").append(next.isEmpty() ? "FALSE" : String.join(" \\/ ", next)).append('\n');
		s.append("Spec == [][Next]_vars\n");
		s.append("====\n");
		return dropUnused(s.toString());
	}

	/**
	 * The module without the prelude operators of xor, div and mod that it does not call, so that a model without them
	 * keeps the text it had before they were added. UseMod goes first: its definition calls UseDiv.
	 */
	private static String dropUnused(String text) {
		String out = text;
		for (String op : List.of("UXor", "UseMod", "UseDiv", "FunctionsGuard", "FunsOver", "PowersetGuard", "BagUnion", "BagSize", "BagCount",
				"BagOf", "MapGet", "SortByKeys", "UseSubSeq", "UsePow")) {
			java.util.regex.Matcher def = java.util.regex.Pattern.compile("\n" + op + "\\([^)]*\\) == ").matcher(out);
			int at = def.find() ? def.start() : -1;
			if (at >= 0 && out.split(java.util.regex.Pattern.quote(op + "("), -1).length == 2) {
				out = out.substring(0, at) + out.substring(out.indexOf('\n', at + 1));
			}
		}
		return out;
	}

	/** Abs: the atomic module with each mapped attribute replaced by its map, for the objects that exist. */
	private String abs(Ir.Refinement r) {
		List<String> with = new ArrayList<>();
		for (Ir.Mapped mapped : r.maps()) {
			St st = base();
			st.locals.put("self", new Loc("self", false));
			String v = Names.attr(mapped.attr());
			with.add(v + " <- [self \\in DOMAIN " + v + " |-> IF self \\in " + mapped.attr().cls().name() + " THEN " + ex(mapped.value(), st)
					+ " ELSE " + v + "[self]]");
		}
		return "Abs == INSTANCE " + atomicName(m.useName()) + (with.isEmpty() ? "" : " WITH " + String.join(", ", with));
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	// ---- the module and the cfg ----

	private String cfg(CheckPlan plan) {
		Safety safety = plan.safety();
		StringBuilder s = new StringBuilder("CONSTANTS\n  Undef = Undef\n");
		for (Ir.Pool p : m.state().pools()) {
			for (int i = 1; i <= p.size().value(); i++) {
				String v = Names.poolValue(p.cls().name(), i);
				s.append("  ").append(v).append(" = ").append(v).append('\n');
			}
		}
		St base = base();
		for (Ir.Constant c : m.constants()) {
			s.append("  ").append(c.name()).append(" = ").append(ex(c.value(), base)).append('\n');
		}
		s.append("SPECIFICATION Spec\n");
		safety.invariants().forEach(i -> s.append("INVARIANT ").append(i.name()).append('\n'));
		plan.properties().forEach(pc -> s.append("PROPERTY ").append(propertyName(pc)).append('\n'));
		s.append("CHECK_DEADLOCK ").append(safety.checkDeadlock() ? "TRUE" : "FALSE").append('\n');
		return s.toString();
	}

	private String module(Program p) {
		StringBuilder s = new StringBuilder();
		constantsAndPrelude(p, s);
		St base = base();
		for (Ir.Assume a : m.assumes()) {
			s.append("ASSUME ").append(a.name()).append(" == ").append(truth(a.body(), base)).append('\n');
		}
		return dropUnused(actionsAndChecks(p, s));
	}

	private void constantsAndPrelude(Program p, StringBuilder s) {
		s.append("EXTENDS Integers, Sequences, FiniteSets, TLC\n");
		List<String> consts = new ArrayList<>(List.of("Undef"));
		for (Ir.Pool pool : m.state().pools()) {
			for (int i = 1; i <= pool.size().value(); i++) {
				consts.add(Names.poolValue(pool.cls().name(), i));
			}
		}
		m.constants().forEach(c -> consts.add(c.name()));
		s.append("CONSTANTS ").append(String.join(", ", consts)).append('\n');
		for (Ir.Pool pool : m.state().pools()) {
			String c = pool.cls().name();
			List<String> values = new ArrayList<>();
			for (int i = 1; i <= pool.size().value(); i++) {
				values.add(Names.poolValue(c, i));
			}
			s.append(Names.pool(c)).append(" == <<").append(String.join(", ", values)).append(">>\n");
		}
		s.append(p.prelude().text());
	}

	private String actionsAndChecks(Program p, StringBuilder s) {
		s.append("VARIABLES ").append(String.join(", ", vars)).append('\n');
		s.append("vars == <<").append(String.join(", ", vars)).append(">>\n");
		queries(s);
		s.append("Init == ").append(init()).append('\n');
		List<String> actionNames = new ArrayList<>();
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.CreateStep c) {
				String n = Names.create(c.cls().name());
				actionNames.add(n);
				nextNames.add(n);
				sources.put(n, c.cls());
				s.append(n).append(" == ").append(createStep(c.cls().name())).append('\n');
			}
		}
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.CallStep c) {
				String n = Names.call(c.op().cls().name(), c.op().name());
				nextNames.add(n);
				sources.put(n, c.op());
				if (c.params().isEmpty()) {
					actionNames.add(n);
					s.append(n).append(" == ").append(callStep(c)).append('\n');
				} else {
					String ref = stepOperator(c, n, s);
					stepRefs.put(c.op(), ref);
					actionNames.add(ref);
				}
			}
		}
		List<String> done = new ArrayList<>();
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.CallRecords r) {
				callRecords(s, r, actionNames);
				done.add("(\\A r \\in " + records(r) + " : " + pcVar(r) + "[r] = \"Done\")");
			}
			if (a instanceof Ir.Processes pr) {
				processes(s, pr, actionNames);
				done.add("(\\A r \\in " + pr.op().cls().name() + " : " + base(pr.op()) + "_pc[r] = \"Done\")");
			}
		}
		if (!done.isEmpty()) {
			// As PlusCal's Terminating: a run whose calls have all ended stutters, so it is no deadlock.
			s.append("Terminating == ").append(String.join(" /\\ ", done)).append(" /\\ UNCHANGED vars\n");
			actionNames.add("Terminating");
			nextNames.add("Terminating");
		}
		s.append("Next == ").append(actionNames.isEmpty() ? "FALSE" : String.join(" \\/ ", actionNames)).append('\n');
		StringBuilder spec = new StringBuilder("Spec == Init /\\ [][Next]_vars");
		p.plan().fairness().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey(java.util.Comparator.comparing(Object::toString)))
				.forEach(f -> {
					String wf = f.getValue() == org.tzi.use.tla.api.Fairness.STRONG ? "SF_vars(" : "WF_vars(";
					String n = Names.call(f.getKey().cls().name(), f.getKey().name());
					Optional<Ir.CallRecords> rec = m.actions().stream().filter(a -> a instanceof Ir.CallRecords r && r.op().equals(f.getKey()))
							.map(Ir.CallRecords.class::cast).findFirst();
					if (rec.isEmpty() && m.actions().stream().anyMatch(a -> a instanceof Ir.Processes pr && pr.op().equals(f.getKey()))) {
						// As PlusCal's fair process: one fairness conjunct per process.
						spec.append(" /\\ (\\A r \\in ").append(poolSet(f.getKey().cls().name())).append(" : ").append(wf).append(n).append("(r)))");
						return;
					}
					spec.append(" /\\ ").append(rec.map(r -> "(\\A r \\in " + records(r) + " : " + wf + n + "(r)))").orElse(wf + stepRefs.getOrDefault(f.getKey(), n) + ")"));
				});
		s.append(spec).append('\n');
		m.refinement().ifPresent(r -> s.append(abs(r)).append('\n'));
		p.plan().properties().forEach(pc -> s.append(propertyName(pc)).append(" == ").append(propertyText(pc)).append('\n'));
		for (Ir.Invariant inv : m.invariants()) {
			St st = base();
			List<String> bound = new ArrayList<>();
			for (Ir.LocalRef v : inv.vars()) {
				String name = v.name().equals("self") ? "self" : "0c__" + v.name();
				bound.add(name);
				st.locals.put(v.name(), new Loc(name, false));
			}
			s.append(inv.name()).append(" == ").append(inv.quiescent() ? quiescent() + " => " : "").append("\\A ").append(String.join(", ", bound)).append(" \\in ").append(inv.context().name()).append(" : ").append(formula(inv.body(), st)).append('\n');
		}
		for (Ir.AssocVar a : m.state().assocs()) {
			multCheck(s, a, a.first(), a.second(), true);
			multCheck(s, a, a.second(), a.first(), false);
		}
		s.append("====\n");
		return s.toString();
	}

	private static String propertyName(PropertyCheck pc) {
		return switch (pc) {
			case PropertyCheck.Angle a -> "Angle_" + Names.call(a.step().cls().name(), a.step().name());
			case PropertyCheck.Refines r -> "Refines";
			case PropertyCheck.Temporal t -> switch (t.property()) {
				case org.tzi.use.tla.api.Always a -> "Always_" + q(a.query());
				case org.tzi.use.tla.api.Eventually e -> "Eventually_" + q(e.query());
				case org.tzi.use.tla.api.LeadsTo l -> "LeadsTo_" + q(l.from()) + "_" + l.to().name();
				case org.tzi.use.tla.api.InfinitelyOften i -> throw new PluginError("infinitelyOften lands in a later unit");
			};
		};
	}

	private static String q(org.tzi.use.tla.api.OpRef op) {
		return Names.call(op.cls().name(), op.name());
	}

	/** A class property holds for every object of the pool while it exists: the object is in the class's variable. */
	private String propertyText(PropertyCheck pc) {
		return switch (pc) {
			case PropertyCheck.Angle a -> "[]<><<" + stepRefs.getOrDefault(a.step(), q(a.step())) + ">>_vars";
			case PropertyCheck.Refines r -> "Abs!Spec";
			case PropertyCheck.Temporal t -> switch (t.property()) {
				case org.tzi.use.tla.api.Always a -> "[](\\A self \\in " + a.query().cls().name() + " : " + holdsQuery(a.query()) + ")";
				case org.tzi.use.tla.api.Eventually e -> "\\A self \\in " + poolSet(e.query().cls().name()) + " : [](" + alive(e.query()) + " => <>(" + alive(e.query()) + " /\\ " + holdsQuery(e.query()) + "))";
				case org.tzi.use.tla.api.LeadsTo l -> "\\A self \\in " + poolSet(l.from().cls().name()) + " : ((" + alive(l.from()) + " /\\ " + holdsQuery(l.from()) + ") ~> (" + alive(l.to()) + " /\\ " + holdsQuery(l.to()) + "))";
				case org.tzi.use.tla.api.InfinitelyOften i -> throw new PluginError("infinitelyOften lands in a later unit");
			};
		};
	}

	/**
	 * Each query as a RECURSIVE operator over self, its parameters and the state variables its body reads, so that a
	 * call inside an action passes the values that the action has computed so far. The state variables are found by
	 * writing each body with every variable as a marker; a call passes its callee's variables, so the loop runs until
	 * no query reads a new one.
	 */
	private void queries(StringBuilder s) {
		Map<org.tzi.use.tla.api.OpRef, String> bodies = new java.util.LinkedHashMap<>();
		boolean changed = true;
		while (changed) {
			changed = false;
			for (Ir.Query q : m.queries()) {
				St st = base();
				vars.forEach(v -> st.cur.put(v, "v__" + v));
				st.locals.put("self", new Loc("self", false));
				q.params().forEach(x -> st.locals.put(x, new Loc("p__" + x, true)));
				StringBuilder checks = new StringBuilder();
				q.pres().forEach(pre -> checks.append(checks.isEmpty() ? "" : " /\\ ").append("Assert(").append(truth(pre.cond(), st)).append(", ")
						.append(quote(q.op() + ": " + pre.message() + " failed")).append(")"));
				String value = ex(q.body(), st);
				String body = checks.isEmpty() ? value : "(IF " + checks + " THEN " + value + " ELSE Undef)";
				if ((!checks.isEmpty() || stops(value)) && stopping.add(q(q.op()))) {
					changed = true;
				}
				List<String> read = vars.stream().filter(v -> java.util.regex.Pattern.compile("\\bv__" + java.util.regex.Pattern.quote(v) + "\\b")
						.matcher(body).find()).toList();
				bodies.put(q.op(), body);
				if (!read.equals(stateOf.put(q.op(), read))) {
					changed = true;
				}
			}
		}
		for (Ir.Query q : m.queries()) {
			int arity = 1 + q.params().size() + stateOf.get(q.op()).size();
			s.append("RECURSIVE ").append(q(q.op())).append('(').append(String.join(", ", java.util.Collections.nCopies(arity, "_"))).append(")\n");
		}
		for (Ir.Query q : m.queries()) {
			List<String> formals = new ArrayList<>(List.of("self"));
			q.params().forEach(x -> formals.add("p__" + x));
			stateOf.get(q.op()).forEach(v -> formals.add("v__" + v));
			s.append(q(q.op())).append('(').append(String.join(", ", formals)).append(") == ").append(bodies.get(q.op())).append('\n');
		}
	}

	/** A call of a query: the receiver, the arguments, then the current value of each state variable it reads. */
	private String queryCall(org.tzi.use.tla.api.OpRef op, String receiver, List<String> args, St st) {
		List<String> actuals = new ArrayList<>(List.of(receiver));
		actuals.addAll(args);
		stateOf.getOrDefault(op, List.of()).forEach(v -> actuals.add(cur(st, v)));
		return q(op) + "(" + String.join(", ", actuals) + ")";
	}

	/** A Boolean query of self, in a temporal property: TRUE only when the query is. */
	private String holdsQuery(org.tzi.use.tla.api.OpRef op) {
		return "(" + queryCall(op, "self", List.of(), base()) + " = TRUE)";
	}

	private static String alive(org.tzi.use.tla.api.OpRef op) {
		return "(self \\in " + op.cls().name() + ")";
	}

	/** Each object of the other end has between lower and upper partners at this end. */
	private void multCheck(StringBuilder s, Ir.AssocVar a, Ir.End end, Ir.End other, boolean endIsFirst) {
		if (!Names.bounded(end)) {
			return;
		}
		String pair = endIsFirst ? "<<y, x>>" : "<<x, y>>";
		String count = "Cardinality({y \\in " + end.cls().name() + " : " + pair + " \\in " + a.name() + "})";
		List<String> parts = new ArrayList<>();
		if (end.mult().lower() > 0) {
			parts.add("(" + count + " >= " + end.mult().lower() + ")");
		}
		end.mult().upper().ifPresent(u -> parts.add("(" + count + " <= " + u + ")"));
		s.append(Names.mult(a.name(), end.role())).append(" == \\A x \\in ").append(other.cls().name()).append(" : ")
				.append(String.join(" /\\ ", parts)).append('\n');
	}

	// ---- states and actions ----

	private String poolSet(String cls) {
		return "{" + Names.pool(cls) + "[i] : i \\in 1..Len(" + Names.pool(cls) + ")}";
	}

	private St base() {
		return new St();
	}

	/** Each variable that the body declares, undefined until a statement assigns it. */
	private static void declare(Ir.Body body, St st) {
		body.locals().forEach(v -> st.locals.put(v.name(), new Loc("Undef", true)));
	}

	/** The value of a variable. One that nothing declares is a fault of the plugin, never the value Undef. */
	private static Loc local(Ir.VarRead v, St st) {
		Loc l = st.locals.get(v.name());
		if (l == null) {
			throw new PluginError("the variable " + v.name() + " has no declaration in scope");
		}
		return l;
	}

	private String cur(St st, String var) {
		return st.cur.getOrDefault(var, var);
	}

	/** The state of Init before its body: no object, every attribute undefined, no link. Literals, so Init is one state. */
	private St empty() {
		St st = new St();
		for (Ir.Pool p : m.state().pools()) {
			st.cur.put(p.cls().name(), "{}");
			st.elems.put(p.cls().name(), new ArrayList<>());
		}
		for (Ir.AttrVar a : m.state().attrs()) {
			st.cur.put(Names.attr(a.attr()), "[o \\in " + poolSet(a.attr().cls().name()) + " |-> Undef]");
		}
		for (Ir.AssocVar a : m.state().assocs()) {
			st.cur.put(a.name(), "{}");
			st.elems.put(a.name(), new ArrayList<>());
		}
		for (Ir.Action a : m.actions()) {
			if (a instanceof Ir.CallRecords r) {
				st.cur.put(pcVar(r), "[r \\in " + records(r) + " |-> \"Idle\"]");
				st.cur.put(selfVar(r), "[r \\in " + records(r) + " |-> Undef]");
				frames(r).forEach(n -> st.cur.put(base(r) + "_" + n, "[r \\in " + records(r) + " |-> Undef]"));
			}
			if (a instanceof Ir.Processes p) {
				String pool = poolSet(p.op().cls().name());
				st.cur.put(base(p.op()) + "_pc", "[r \\in " + pool + " |-> " + quote(p.body().steps().get(0).label().name()) + "]");
				frames(p.body()).forEach(n -> st.cur.put(base(p.op()) + "_" + n, "[r \\in " + pool + " |-> Undef]"));
				if (!p.procedures().isEmpty()) {
					st.cur.put(base(p.op()) + "_stack", "[r \\in " + pool + " |-> <<>>]");
				}
				for (Ir.Procedure q : p.procedures()) {
					frames(q).forEach(n -> st.cur.put(base(p.op()) + "_" + base(q.op()) + "_" + n, "[r \\in " + pool + " |-> Undef]"));
				}
			}
		}
		return st;
	}

	private String init() {
		St st = empty();
		if (m.init().isEmpty()) {
			return finish(st, new Ctx(true, "Init"));
		}
		Ir.InitCall call = m.init().get();
		declare(call.body(), st);
		List<Ir.Stmt> stmts = new ArrayList<>();
		stmts.add(new Ir.Create(new Ir.LocalRef("self"), call.op().cls()));
		stmts.addAll(call.body().steps().get(0).stmts());
		return run(stmts, st, new Ctx(true, call.op().toString()));
	}

	private String createStep(String cls) {
		St st = base();
		List<String> parts = new ArrayList<>();
		parts.add("(" + cls + "' = (" + cls + " \\cup {o}))");
		Set<String> written = new LinkedHashSet<>(List.of(cls));
		for (Ir.AttrVar a : attrsOf.get(cls)) {
			String init = a.init().map(e -> ex(e, st)).orElse("Undef");
			String v = Names.attr(a.attr());
			parts.add("(" + v + "' = [" + v + " EXCEPT ![o] = " + init + "])");
			written.add(v);
		}
		unchanged(parts, written);
		return "(({" + Names.pool(cls) + "[i] : i \\in 1..Len(" + Names.pool(cls) + ")} \\ " + cls + ") # {}) /\\ (LET o == FirstFree("
				+ Names.pool(cls) + ", " + cls + ") IN (" + String.join(" /\\ ", parts) + "))";
	}

	private String callStep(Ir.CallStep c) {
		St st = base();
		st.locals.put("self", new Loc("self", false));
		List<String> parts = new ArrayList<>();
		for (Ir.Expr pre : c.pres()) {
			parts.add(truth(pre, st));
		}
		declare(c.body(), st);
		parts.add(run(c.body().steps().get(0).stmts(), st, new Ctx(false, c.op().toString())));
		return "\\E self \\in " + c.op().cls().name() + " : (" + String.join(" /\\ ", parts) + ")";
	}

	/**
	 * Writes a call step with a parameter as a step operator, C_op(self, p__a, ...), guarded by self \in C and each
	 * parameter's domain. Returns its Next disjunct, which binds self over the pool: TLC splits a constant bound, so it
	 * labels each edge with the arguments, such as C_op(C_1,TRUE), and a bound that reads a variable labels it Next.
	 */
	private String stepOperator(Ir.CallStep c, String n, StringBuilder s) {
		St st = base();
		st.locals.put("self", new Loc("self", false));
		String cls = c.op().cls().name();
		List<String> formals = new ArrayList<>(List.of("self"));
		List<String> parts = new ArrayList<>(List.of("(self \\in " + cls + ")"));
		StringBuilder bound = new StringBuilder("\\E self \\in " + poolSet(cls) + " : ");
		for (java.util.Map.Entry<String, Ir.Expr> p : c.params().entrySet()) {
			String x = "p__" + p.getKey();
			String domain = ex(p.getValue(), st);
			boolean undef = p.getValue() instanceof Ir.SetLit d && d.elements().stream().anyMatch(Ir.UndefLit.class::isInstance);
			st.locals.put(p.getKey(), new Loc(x, undef));
			formals.add(x);
			parts.add("(" + x + " \\in " + domain + ")");
			bound.append("\\E ").append(x).append(" \\in ").append(domain).append(" : ");
		}
		for (Ir.Expr pre : c.pres()) {
			parts.add(truth(pre, st));
		}
		declare(c.body(), st);
		parts.add(run(c.body().steps().get(0).stmts(), st, new Ctx(false, c.op().toString())));
		String args = String.join(", ", formals);
		s.append(n).append("(").append(args).append(") == ").append(String.join(" /\\ ", parts)).append('\n');
		return "(" + bound + n + "(" + args + "))";
	}

	private void unchanged(List<String> parts, Set<String> written) {
		List<String> rest = vars.stream().filter(v -> !written.contains(v)).toList();
		if (!rest.isEmpty()) {
			parts.add("(UNCHANGED <<" + String.join(", ", rest) + ">>)");
		}
	}

	// ---- statements ----

	private String finish(St st, Ctx c) {
		List<String> parts = new ArrayList<>();
		if (c.closed()) {
			for (String v : vars) {
				parts.add("(" + v + " = " + cur(st, v) + ")");
			}
		} else {
			for (String v : vars) {
				if (st.written.contains(v)) {
					parts.add("(" + v + "' = " + cur(st, v) + ")");
				}
			}
			unchanged(parts, st.written);
		}
		return "(" + String.join(" /\\ ", parts) + ")";
	}

	private String fresh(St st, String base) {
		int k = st.ver.merge(base, 1, Integer::sum);
		String name = base + "_" + k;
		String other = names.top().get(name);
		if (other != null) {
			throw new Clash(name, other);
		}
		return name;
	}

	private static List<Ir.Stmt> concat(List<Ir.Stmt> a, List<Ir.Stmt> b) {
		List<Ir.Stmt> all = new ArrayList<>(a);
		all.addAll(b);
		return all;
	}

	private String run(List<Ir.Stmt> stmts, St st, Ctx c) {
		if (stmts.isEmpty()) {
			return finish(st, c);
		}
		Ir.Stmt s = stmts.get(0);
		List<Ir.Stmt> rest = stmts.subList(1, stmts.size());
		if (s instanceof Ir.If f) {
			String cond = truth(f.cond(), st);
			return "(IF " + cond + " THEN " + run(concat(f.then(), rest), st.copy(), c) + " ELSE "
					+ run(concat(f.otherwise(), rest), st.copy(), c) + ")";
		}
		if (s instanceof Ir.Skip) {
			return run(rest, st, c);
		}
		if (s instanceof Ir.Either e) {
			List<String> parts = new ArrayList<>();
			for (Ir.Branch b : e.branches()) {
				String await = b.await().map(x -> truth(x, st) + " /\\ ").orElse("");
				parts.add("(" + await + run(concat(b.stmts(), rest), st.copy(), c) + ")");
			}
			return "(" + String.join(" \\/ ", parts) + ")";
		}
		if (s instanceof Ir.With w) {
			String bound = "w__" + w.v().name();
			String range = ex(w.range(), st);
			String enabled = definedGuard(st, w.range());
			St inner = st.copy();
			inner.locals.put(w.v().name(), new Loc(bound, may(w.range(), st).elems()));
			String await = w.await().map(x -> truth(x, inner) + " /\\ ").orElse("");
			String body = "(\\E " + bound + " \\in " + range + " : (" + await + run(concat(w.stmts(), rest), inner, c) + "))";
			return enabled == null ? body : "(" + enabled + " /\\ " + body + ")";
		}
		if (s instanceof Ir.Assert a) {
			String message = c.op() + ": assertion '" + a.message() + "' failed";
			return "(Assert(" + truth(a.cond(), st) + ", " + quote(message) + ") /\\ " + run(rest, st, c) + ")";
		}
		if (s instanceof Ir.AssignAttr a) {
			String var = Names.attr(a.attr());
			String value = "[" + cur(st, var) + " EXCEPT ![" + ex(a.receiver(), st) + "] = " + ex(a.value(), st) + "]";
			String enabled = c.closed() ? null : definedGuard(st, a.receiver());
			String body = bind(st, var, value, c, rest);
			return enabled == null ? body : "(" + enabled + " /\\ " + body + ")";
		}
		if (s instanceof Ir.AssignLocal a) {
			String value = ex(a.value(), st);
			boolean undef = undef(a.value(), st);
			if (c.rec() != null) {
				// A local of a call record lives across its steps: one frame variable per local, indexed by record.
				String fv = c.frame() + "_" + a.v().name();
				String text = atomic(value) ? value : number(st);
				String let = atomic(value) ? "" : "LET " + text + " == " + value + " IN ";
				st.locals.put(a.v().name(), new Loc("(" + text + ")", undef));
				return let + bind(st, fv, "[" + cur(st, fv) + " EXCEPT ![r] = " + text + "]", c, rest);
			}
			if (c.closed() && atomic(value)) {
				st.locals.put(a.v().name(), new Loc("(" + value + ")", undef));
				return run(rest, st, c);
			}
			String name = fresh(st, a.v().name());
			st.locals.put(a.v().name(), new Loc(name, undef));
			return "LET " + name + " == " + value + " IN " + run(rest, st, c);
		}
		if (s instanceof Ir.LinkInsert l) {
			String pair = "<<" + ex(l.first(), st) + ", " + ex(l.second(), st) + ">>";
			List<String> known = st.elems.get(l.assoc());
			if (c.closed() && known != null) {
				known.add(pair);
				st.cur.put(l.assoc(), "{" + String.join(", ", known) + "}");
				st.written.add(l.assoc());
				return run(rest, st, c);
			}
			String before = cur(st, l.assoc());
			String enabled = definedGuard(st, l.first(), l.second());
			String fresh = "(" + pair + " \\notin " + before + ")";
			String guard = enabled == null ? fresh : "(" + enabled + " /\\ " + fresh + ")";
			String body = bind(st, l.assoc(), "(" + before + " \\cup {" + pair + "})", c, rest);
			return "(" + guard + " /\\ " + body + ")";
		}
		if (s instanceof Ir.Create cr) {
			return create(cr, st, c, rest);
		}
		if (atomic && s instanceof Ir.ProcCall) {
			// ModelAnalysis refuses a call under refines atomic, so this reading runs only with that rule disabled.
			return run(rest, st, c);
		}
		if (s instanceof Ir.ProcCall call) {
			return call(call, (Ir.Goto) rest.get(0), st, c);
		}
		if (atomic && s instanceof Ir.Goto) {
			// The atomic reading holds every step's statements without the gotos, at any depth.
			return run(rest, st, c);
		}
		if (s instanceof Ir.Goto g && c.proc() != null && g.target().name().equals("Done")) {
			return ret(c.proc(), st, c);
		}
		if (s instanceof Ir.Goto g) {
			if (c.rec() == null) {
				throw new PluginError("a goto outside a body run by call records");
			}
			String v = c.rec() + "_pc";
			return bind(st, v, "[" + cur(st, v) + " EXCEPT ![r] = " + quote(g.target().name()) + "]", c, List.of());
		}
		throw new PluginError("a statement lands in a later unit");
	}

	/**
	 * A procedure call (1.12): push a frame with the return point and the callee's frame variables, bind the receiver
	 * and the parameters, reset the locals, and go to the callee's first label. An undefined receiver disables the step,
	 * so the process stays at its label (1.13).
	 */
	private String call(Ir.ProcCall call, Ir.Goto ret, St st, Ctx c) {
		Ir.Procedure q = procs.get(call.callee());
		String qb = c.rec() + "_" + base(q.op());
		Map<String, String> next = new java.util.LinkedHashMap<>();
		List<String> saved = new ArrayList<>(List.of("pc |-> " + quote(ret.target().name())));
		for (String f : frames(q)) {
			saved.add(f + " |-> " + cur(st, qb + "_" + f) + "[r]");
			next.put(qb + "_" + f, "Undef");
		}
		next.put(qb + "_self", ex(call.receiver(), st));
		for (int i = 0; i < q.params().size(); i++) {
			next.put(qb + "_" + q.params().get(i), ex(call.args().get(i), st));
		}
		String stack = c.rec() + "_stack";
		next.put(stack, "<<[" + String.join(", ", saved) + "]>> \\o " + cur(st, stack) + "[r]");
		next.put(c.rec() + "_pc", quote(q.body().steps().get(0).label().name()));
		List<String> guards = new ArrayList<>();
		Optional.ofNullable(definedGuard(st, call.receiver())).ifPresent(guards::add);
		pres(q, call, st).ifPresent(guards::add);
		String guard = guards.isEmpty() ? null : String.join(" /\\ ", guards);
		String body = assignAt(next, st, c);
		return guard == null ? body : "(" + guard + " /\\ " + body + ")";
	}

	/** The preconditions of the callee, over the receiver and the arguments. One that is not true disables the step, as in USE. */
	private Optional<String> pres(Ir.Procedure q, Ir.ProcCall call, St st) {
		if (q.pres().isEmpty()) {
			return Optional.empty();
		}
		St callee = st.copy();
		StringBuilder lets = new StringBuilder();
		callee.locals.clear();
		callee.locals.put("self", new Loc(share(ex(call.receiver(), st), callee, lets), false));
		for (int i = 0; i < q.params().size(); i++) {
			callee.locals.put(q.params().get(i), new Loc(share(ex(call.args().get(i), st), callee, lets), undef(call.args().get(i), st)));
		}
		String text = q.pres().stream().map(x -> truth(x, callee)).collect(Collectors.joining(" /\\ "));
		return Optional.of(in(lets, "(" + text + ")"));
	}

	/** The end of a procedure: pop the frame, go back to its return point and restore the callee's frame variables. */
	private String ret(Ir.Procedure q, St st, Ctx c) {
		String stack = c.rec() + "_stack";
		String head = "Head(" + cur(st, stack) + "[r])";
		Map<String, String> next = new java.util.LinkedHashMap<>();
		next.put(c.rec() + "_pc", head + ".pc");
		for (String f : frames(q)) {
			next.put(c.frame() + "_" + f, head + "." + f);
		}
		next.put(stack, "Tail(" + cur(st, stack) + "[r])");
		return assignAt(next, st, c);
	}

	/** Set each variable at the process r to its value, all read in the state before, and end the step. */
	private String assignAt(Map<String, String> next, St st, Ctx c) {
		Map<String, String> values = new java.util.LinkedHashMap<>();
		next.forEach((v, x) -> values.put(v, "[" + cur(st, v) + " EXCEPT ![r] = " + x + "]"));
		values.forEach((v, x) -> {
			st.cur.put(v, x);
			st.written.add(v);
		});
		return finish(st, c);
	}

	/** A conjunct that is false when one of the expressions can be undefined and is, or null when none can be. */
	private String definedGuard(St st, Ir.Expr... es) {
		List<String> tests = new ArrayList<>();
		for (Ir.Expr x : es) {
			if (undef(x, st)) {
				tests.add("((" + ex(x, st) + ") # Undef)");
			}
		}
		return tests.isEmpty() ? null : String.join(" /\\ ", tests);
	}

	/** LET var_k == value IN rest. In the initial state the value is written inline, unless it copies an inline value. */
	private String bind(St st, String var, String value, Ctx c, List<Ir.Stmt> rest) {
		st.written.add(var);
		boolean inline = c.closed() && !copies(value, var, st);
		st.elems.remove(var);
		if (inline) {
			st.cur.put(var, value);
			return run(rest, st, c);
		}
		String name = fresh(st, setVars.contains(var) ? var + "_s" : var);
		st.cur.put(var, name);
		return "LET " + name + " == " + value + " IN " + run(rest, st, c);
	}

	/** True when the value prints the inline text of a state variable a second time, next to the text that it updates. */
	private boolean copies(String value, String var, St st) {
		String updated = value.substring(value.indexOf(cur(st, var)) + cur(st, var).length());
		return vars.stream().map(v -> cur(st, v)).anyMatch(text -> !atomic(text) && updated.contains(text));
	}

	private String create(Ir.Create cr, St st, Ctx c, List<Ir.Stmt> rest) {
		String cls = cr.cls().name();
		int size = poolSize.get(cls);
		List<String> known = st.elems.get(cls);
		St closedBase = base();
		if (c.closed() && known != null && known.size() < size) {
			String obj = Names.poolValue(cls, known.size() + 1);
			known.add(obj);
			st.cur.put(cls, "{" + String.join(", ", known) + "}");
			st.written.add(cls);
			st.locals.put(cr.target().name(), new Loc(obj, false));
			for (Ir.AttrVar a : attrsOf.get(cls)) {
				String v = Names.attr(a.attr());
				st.cur.put(v, "[" + cur(st, v) + " EXCEPT ![" + obj + "] = " + a.init().map(e -> ex(e, closedBase)).orElse("Undef") + "]");
				st.written.add(v);
			}
			return run(rest, st, c);
		}
		String message = c.op() + ": the pool of " + cls + " (objects=" + size + ") is full";
		String alive = cur(st, cls);
		String guard = "Assert((" + alive + " # " + poolSet(cls) + "), " + quote(message) + ")";
		String obj = fresh(st, cr.target().name());
		StringBuilder lets = new StringBuilder("LET " + obj + " == FirstFree(" + Names.pool(cls) + ", " + alive + ") IN ");
		String set = fresh(st, cls + "_s");
		lets.append("LET ").append(set).append(" == (").append(alive).append(" \\cup {").append(obj).append("}) IN ");
		st.cur.put(cls, set);
		st.elems.remove(cls);
		st.written.add(cls);
		st.locals.put(cr.target().name(), new Loc(obj, false));
		for (Ir.AttrVar a : attrsOf.get(cls)) {
			String v = Names.attr(a.attr());
			String name = fresh(st, v);
			String init = a.init().map(e -> ex(e, closedBase)).orElse("Undef");
			lets.append("LET ").append(name).append(" == [").append(cur(st, v)).append(" EXCEPT ![").append(obj).append("] = ")
					.append(init).append("] IN ");
			st.cur.put(v, name);
			st.written.add(v);
		}
		String fv = c.frame() + "_" + cr.target().name();
		String tail = c.rec() == null ? run(rest, st, c) : bind(st, fv, "[" + cur(st, fv) + " EXCEPT ![r] = " + obj + "]", c, rest);
		return "(" + guard + " /\\ (" + lets + tail + "))";
	}

	// ---- expressions ----

	private static String quote(String text) {
		return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
	}

	/** A formula as a TLA+ state predicate. ENABLED reads the disjunction of the receiver's process steps. */
	private String formula(Ir.Formula f, St st) {
		return switch (f) {
			case Ir.Holds h -> truth(h.expr(), st);
			case Ir.EnabledOf en -> "(ENABLED " + base(en.process()) + "(" + ex(en.receiver(), st) + "))";
			case Ir.Not n -> falsity(n.f(), st);
			case Ir.And a -> "(" + formula(a.a(), st) + " /\\ " + formula(a.b(), st) + ")";
			case Ir.Or o -> "(" + formula(o.a(), st) + " \\/ " + formula(o.b(), st) + ")";
			case Ir.Implies i -> "(" + falsity(i.a(), st) + " \\/ " + formula(i.b(), st) + ")";
			case Ir.ForAllObj q -> quantified("\\A ", q.v(), q.cls(), q.body(), st);
			case Ir.ExistsObj q -> quantified("\\E ", q.v(), q.cls(), q.body(), st);
		};
	}

	/** The formula is false. That is not the negation of formula(), because a part can be undefined. */
	private String falsity(Ir.Formula f, St st) {
		return switch (f) {
			case Ir.Holds h -> "((" + ex(h.expr(), st) + ") = FALSE)";
			case Ir.Not n -> formula(n.f(), st);
			case Ir.And a -> "(" + falsity(a.a(), st) + " \\/ " + falsity(a.b(), st) + ")";
			case Ir.Or o -> "(" + falsity(o.a(), st) + " /\\ " + falsity(o.b(), st) + ")";
			case Ir.Implies i -> "(" + formula(i.a(), st) + " /\\ " + falsity(i.b(), st) + ")";
			case Ir.EnabledOf en -> "(~" + formula(en, st) + ")";
			case Ir.ForAllObj q -> "(~" + formula(q, st) + ")";
			case Ir.ExistsObj q -> "(~" + formula(q, st) + ")";
		};
	}

	private String quantified(String quantifier, Ir.LocalRef v, org.tzi.use.tla.api.ClassRef cls, Ir.Formula body, St st) {
		String bound = "it__" + v.name();
		Loc saved = st.locals.put(v.name(), new Loc(bound, false));
		String text = formula(body, st);
		if (saved == null) {
			st.locals.remove(v.name());
		} else {
			st.locals.put(v.name(), saved);
		}
		return quant(quantifier, bound, cls.name(), text);
	}

	private String truth(Ir.Expr e, St st) {
		return "((" + ex(e, st) + ") = TRUE)";
	}

	private boolean undef(Ir.Expr e, St st) {
		return may(e, st).undef();
	}

	private boolean undef(List<Ir.Expr> es, St st) {
		return es.stream().anyMatch(x -> undef(x, st));
	}

	/** What an expression can give. undef: the undefined value. elems: a collection with an undefined element. */
	private record May(boolean undef, boolean elems) {
		static final May NEITHER = new May(false, false);
		static final May BOTH = new May(true, true);
	}

	/**
	 * The one place that decides whether a value can be undefined. No default case, so an expression added later has to
	 * state its answer, and the answer is yes unless USE's evaluator never gives undefined.
	 */
	private May may(Ir.Expr e, St st) {
		return switch (e) {
			case Ir.IntLit x -> May.NEITHER;
			case Ir.BoolLit x -> May.NEITHER;
			case Ir.StrLit x -> May.NEITHER;
			case Ir.AllOf x -> May.NEITHER;
			case Ir.IsUndef x -> May.NEITHER;
			case Ir.RecordLit x -> May.NEITHER;
			case Ir.UndefLit x -> May.BOTH;
			case Ir.AttrRead x -> May.BOTH;
			case Ir.AnyOf x -> May.BOTH;
			case Ir.FirstMatch x -> May.BOTH;
			case Ir.QueryCall x -> May.BOTH;
			case Ir.Let x -> May.BOTH;
			case Ir.FieldRead x -> May.BOTH;
			case Ir.VarRead x -> new May(local(x, st).undef(), true);
			case Ir.ConstRef x -> m.constants().stream().filter(c -> c.name().equals(x.name())).findFirst().map(c -> may(c.value(), st)).orElse(May.BOTH);
			case Ir.SetLit x -> new May(false, undef(x.elements(), st));
			case Ir.SeqLit x -> new May(false, undef(x.elements(), st));
			case Ir.Range x -> new May(false, undef(List.of(x.lo(), x.hi()), st));
			case Ir.Arith x -> new May(x.op() == Ir.ArithOp.DIV || x.op() == Ir.ArithOp.MOD || undef(List.of(x.a(), x.b()), st), false);
			case Ir.Compare x -> new May(x.op() != Ir.CompareOp.EQ && x.op() != Ir.CompareOp.NE && undef(List.of(x.a(), x.b()), st), false);
			case Ir.BoolOp x -> new May(undef(x.args(), st), false);
			case Ir.Quant x -> new May(undef(x.s(), st), false);
			case Ir.SetOp x -> switch (x.op()) {
				case IN -> May.NEITHER;
				case MINUS -> new May(undef(List.of(x.s(), x.x()), st), may(x.s(), st).elems());
				case INCLUDING -> new May(undef(x.s(), st), may(x.s(), st).elems() || undef(x.x(), st));
			};
			case Ir.IfThen x -> {
				May then = may(x.then(), st);
				May otherwise = may(x.otherwise(), st);
				yield new May(undef(x.cond(), st) || then.undef() || otherwise.undef(), then.elems() || otherwise.elems());
			}
			case Ir.Unary x -> switch (x.op()) {
				case FIRST, LAST -> May.BOTH;
				case CARD, LEN, SET_EMPTY, SET_NOT_EMPTY, SEQ_EMPTY, SEQ_NOT_EMPTY, BAG_SIZE, POWERSET -> new May(undef(x.e(), st), false);
				case BAG_OF, SET_TO_BAG, SEQ_TO_SET -> may(x.e(), st);
				case MAP_KEYS, FLATTEN_SETS, FLATTEN_SEQS, FLATTEN_BAGS -> new May(undef(x.e(), st), true);
			};
			case Ir.Binary x -> switch (x.op()) {
				case EXCLUDES, COUNT, BAG_COUNT -> May.NEITHER;
				case MAP_GET, FUNCTIONS -> May.BOTH;
				case INCLUDES_ALL, POW, PRODUCT -> new May(undef(List.of(x.a(), x.b()), st), false);
				case APPEND -> new May(undef(x.a(), st), may(x.a(), st).elems() || undef(x.b(), st));
				case UNION, INTERSECTION, CONCAT, BAG_UNION -> new May(undef(List.of(x.a(), x.b()), st), may(x.a(), st).elems() || may(x.b(), st).elems());
			};
			case Ir.Filter x -> may(x.s(), st);
			case Ir.SortBy x -> may(x.s(), st);
			case Ir.SetMap x -> new May(undef(x.s(), st), bound(x.v(), "", x.s(), st, () -> undef(x.body(), st)));
			case Ir.SubSeq x -> new May(true, may(x.s(), st).elems());
			case Ir.MapLit x -> new May(undef(x.keys(), st) || undef(x.values(), st), false);
			case Ir.MapPut x -> new May(undef(List.of(x.m(), x.k(), x.v()), st), false);
		};
	}

	/**
	 * True when the text calls an operator that can stop TLC where USE's evaluator stops: a query with a precondition, or
	 * a size limit. USE evaluates every let value, argument and element, and TLC only what it needs, so force() and
	 * quant() make TLC evaluate such a text.
	 */
	private boolean stops(String text) {
		return stopping.stream().anyMatch(op -> text.contains(op + "("));
	}

	/** body, after the value of text when the text can stop TLC. */
	private String force(String text, String body) {
		return stops(text) ? "(CASE " + text + " = " + text + " -> " + body + ")" : body;
	}

	/** A quantifier over a set. It reads every element when the body can stop TLC. */
	private String quant(String quantifier, String bound, String set, String body) {
		return stops(body) ? "(" + quantifier + "b__ \\in {" + body + " : " + bound + " \\in " + set + "} : b__)"
				: "(" + quantifier + bound + " \\in " + set + " : " + body + ")";
	}

	/** body with v bound to an element of range, written as bound, then v's earlier binding restored. */
	private <T> T bound(Ir.LocalRef v, String bound, Ir.Expr range, St st, java.util.function.Supplier<T> body) {
		Loc saved = st.locals.put(v.name(), new Loc(bound, may(range, st).elems()));
		T text = body.get();
		if (saved == null) {
			st.locals.remove(v.name());
		} else {
			st.locals.put(v.name(), saved);
		}
		return text;
	}

	/** The new expressions of U11: the undefined rule guards each one whose operands can be undefined. */
	private String exU11(Ir.Expr e, St st) {
		return switch (e) {
			case Ir.IfThen f -> {
				StringBuilder lets = new StringBuilder();
				String cond = undef(f.cond(), st) ? share(ex(f.cond(), st), st, lets) : ex(f.cond(), st);
				String body = "(IF ((" + cond + ") = TRUE) THEN " + ex(f.then(), st) + " ELSE " + ex(f.otherwise(), st) + ")";
				yield in(lets, undef(f.cond(), st) ? "(IF (" + cond + ") = Undef THEN Undef ELSE " + body + ")" : body);
			}
			case Ir.Let l -> {
				String name = "l__" + l.v().name();
				String value = ex(l.value(), st);
				Loc saved = st.locals.put(l.v().name(), new Loc(name, true));
				String body = ex(l.body(), st);
				if (saved == null) {
					st.locals.remove(l.v().name());
				} else {
					st.locals.put(l.v().name(), saved);
				}
				yield "(LET " + name + " == " + value + " IN " + (stops(value) ? "(CASE " + name + " = " + name + " -> " + body + ")" : body) + ")";
			}
			case Ir.Unary u -> {
				StringBuilder lets = new StringBuilder();
				boolean repeats = u.op() == Ir.UnaryOp.FIRST || u.op() == Ir.UnaryOp.LAST || u.op() == Ir.UnaryOp.SEQ_TO_SET;
				String operand = ex(u.e(), st);
				String x = repeats || undef(u.e(), st) ? share(operand, st, lets) : operand;
				String body = switch (u.op()) {
					case CARD -> "Cardinality(" + x + ")";
					case LEN -> "Len(" + x + ")";
					case SET_EMPTY -> "(" + x + " = {})";
					case SET_NOT_EMPTY -> "(" + x + " # {})";
					case SEQ_EMPTY -> "(" + x + " = <<>>)";
					case SEQ_NOT_EMPTY -> "(" + x + " # <<>>)";
					case FIRST -> "(IF " + x + " = <<>> THEN Undef ELSE Head(" + x + "))";
					case LAST -> "(IF " + x + " = <<>> THEN Undef ELSE " + x + "[Len(" + x + ")])";
					case BAG_OF -> "BagOf(" + x + ")";
					case SET_TO_BAG -> "[e__ \\in " + x + " |-> 1]";
					case SEQ_TO_SET -> "{" + x + "[j__] : j__ \\in DOMAIN " + x + "}";
					case BAG_SIZE -> "BagSize(" + x + ")";
					case MAP_KEYS -> "(DOMAIN " + x + ")";
					case POWERSET -> "PowersetGuard(" + x + ")";
					case FLATTEN_SETS -> "(UNION " + x + ")";
					case FLATTEN_SEQS -> "(UNION {{s__[j__] : j__ \\in DOMAIN s__} : s__ \\in " + x + "})";
					case FLATTEN_BAGS -> "(UNION {DOMAIN b__ : b__ \\in " + x + "})";
				};
				yield in(lets, undef(u.e(), st) ? "(IF ((" + x + ") = Undef) THEN Undef ELSE " + body + ")" : body);
			}
			case Ir.Binary b -> {
				java.util.function.BiFunction<String, String, String> body = (a, x) -> switch (b.op()) {
					case UNION -> "(" + a + " \\cup " + x + ")";
					case INTERSECTION -> "(" + a + " \\cap " + x + ")";
					case INCLUDES_ALL -> "(" + x + " \\subseteq " + a + ")";
					case EXCLUDES -> "(" + x + " \\notin " + a + ")";
					case COUNT -> "(IF " + x + " \\in " + a + " THEN 1 ELSE 0)";
					case APPEND -> "Append(" + a + ", " + x + ")";
					case CONCAT -> "(" + a + " \\o " + x + ")";
					case BAG_UNION -> "BagUnion(" + a + ", " + x + ")";
					case BAG_COUNT -> "BagCount(" + a + ", " + x + ")";
					case PRODUCT -> "{[first |-> p__, second |-> q__] : p__ \\in " + a + ", q__ \\in " + x + "}";
					case FUNCTIONS -> "FunctionsGuard(" + a + ", " + x + ")";
					case POW -> "UsePow(" + a + ", " + x + ")";
					case MAP_GET -> "MapGet(" + a + ", " + x + ")";
				};
				String other = switch (b.op()) {
					case EXCLUDES -> "FALSE";
					case COUNT, BAG_COUNT -> "0";
					default -> "Undef";
				};
				yield switch (b.op()) {
					case EXCLUDES, COUNT, BAG_COUNT, APPEND -> {
						String right = ex(b.b(), st);
						yield force(right, guarded(List.of(b.a()), other, st, t -> body.apply(t.get(0), right)));
					}
					case UNION, INTERSECTION, INCLUDES_ALL, CONCAT, BAG_UNION, PRODUCT, FUNCTIONS, POW, MAP_GET ->
						guarded(List.of(b.a(), b.b()), st, t -> body.apply(t.get(0), t.get(1)));
				};
			}
			case Ir.Range r -> {
				StringBuilder lets = new StringBuilder();
				boolean maybe = undef(r.lo(), st) || undef(r.hi(), st);
				String lo = maybe || r.seq() ? share(ex(r.lo(), st), st, lets) : ex(r.lo(), st);
				String hi = maybe ? share(ex(r.hi(), st), st, lets) : ex(r.hi(), st);
				String body = r.seq() ? "[i__ \\in 1..(" + hi + " - " + lo + " + 1) |-> " + lo + " + i__ - 1]" : "(" + lo + ".." + hi + ")";
				yield in(lets, maybe ? "(IF (" + lo + ") = Undef \\/ (" + hi + ") = Undef THEN " + (r.seq() ? "<<Undef>>" : "{Undef}") + " ELSE " + body + ")" : body);
			}
			case Ir.Filter f -> {
				String it = "it__" + f.v().name();
				yield guarded(List.of(f.s()), st, t -> {
					String test = bound(f.v(), it, f.s(), st, () -> truth(f.body(), st));
					String keep = f.reject() ? "~" + test : test;
					return f.seq() ? "SelectSeq(" + t.get(0) + ", LAMBDA " + it + " : " + keep + ")" : "{" + it + " \\in " + t.get(0) + " : " + keep + "}";
				});
			}
			case Ir.SetMap f -> {
				String it = "it__" + f.v().name();
				yield guarded(List.of(f.s()), st, t -> "{" + bound(f.v(), it, f.s(), st, () -> ex(f.body(), st)) + " : " + it + " \\in " + t.get(0) + "}");
			}
			case Ir.FirstMatch f -> {
				String it = "it__" + f.v().name();
				yield guarded(List.of(f.s()), st, t -> {
					StringBuilder lets = new StringBuilder();
					String matches = share("SelectSeq(" + t.get(0) + ", LAMBDA " + it + " : " + bound(f.v(), it, f.s(), st, () -> truth(f.body(), st)) + ")", st, lets);
					return in(lets, "(IF " + matches + " = <<>> THEN Undef ELSE Head(" + matches + "))");
				});
			}
			case Ir.QueryCall c -> guarded(List.of(c.receiver()), st, t -> {
				List<String> args = c.args().stream().map(x -> ex(x, st)).toList();
				String call = queryCall(c.op(), t.get(0), args, st);
				for (String arg : args) {
					call = force(arg, call);
				}
				return call;
			});
			case Ir.AllOf a -> cur(st, a.cls().name());
			case Ir.SubSeq s -> guarded(List.of(s.s(), s.lo(), s.hi()), st, t -> "UseSubSeq(" + t.get(0) + ", " + t.get(1) + ", " + t.get(2) + ")");
			case Ir.SortBy s -> {
				yield guarded(List.of(s.s()), st, t -> {
					StringBuilder lets = new StringBuilder();
					String seq = share(t.get(0), st, lets);
					String key = bound(s.v(), seq + "[k__]", s.s(), st, () -> ex(s.key(), st));
					return in(lets, "SortByKeys(" + seq + ", [k__ \\in DOMAIN " + seq + " |-> " + key + "])");
				});
			}
			case Ir.RecordLit r -> "[" + r.parts().stream().map(p -> p.name() + " |-> " + ex(p.value(), st)).collect(Collectors.joining(", ")) + "]";
			case Ir.FieldRead f -> guarded(List.of(f.t()), st, t -> t.get(0) + "." + f.name());
			case Ir.MapLit m -> {
				List<Ir.Expr> all = new ArrayList<>(m.keys());
				all.addAll(m.values());
				yield guarded(all, st, t -> {
					int n = m.keys().size();
					List<String> pairs = new ArrayList<>();
					for (int i = n - 1; i >= 0; i--) {
						pairs.add("(" + t.get(i) + " :> " + t.get(n + i) + ")");
					}
					return "(" + String.join(" @@ ", pairs) + ")";
				});
			}
			case Ir.MapPut m -> guarded(List.of(m.m(), m.k(), m.v()), st, t -> "((" + t.get(1) + " :> " + t.get(2) + ") @@ " + t.get(0) + ")");
			default -> throw new PluginError("an expression lands in a later unit");
		};
	}

	/** (IF a = Undef \/ b = Undef THEN Undef ELSE body), or the body when no operand can be undefined. body gets the text of each operand. */
	private String guarded(List<Ir.Expr> operands, St st, java.util.function.Function<List<String>, String> body) {
		return guarded(operands, "Undef", st, body);
	}

	/** The same, with the value that USE gives for an undefined operand. */
	private String guarded(List<Ir.Expr> operands, String other, St st, java.util.function.Function<List<String>, String> body) {
		StringBuilder lets = new StringBuilder();
		List<String> texts = new ArrayList<>();
		List<String> tests = new ArrayList<>();
		for (Ir.Expr x : operands) {
			String text = ex(x, st);
			if (undef(x, st) || stops(text)) {
				text = share(text, st, lets);
				tests.add("((" + text + ") = Undef)");
			}
			texts.add(text);
		}
		String value = body.apply(texts);
		return in(lets, tests.isEmpty() ? value : "(IF " + String.join(" \\/ ", tests) + " THEN " + other + " ELSE " + value + ")");
	}

	private static boolean atomic(String text) {
		return ATOM.matcher(text).matches();
	}

	/**
	 * A new name for a binding. It starts with a digit, which no USE identifier does, and its number is new in the
	 * definition, so it clashes with no name of the model, no bound variable and no other binding.
	 */
	private static String number(St st) {
		return st.ver.merge("", 1, Integer::sum) + "v";
	}

	/**
	 * A text that may be printed any number of times: the text itself when it is an atom, else a name that a LET added
	 * to lets binds to it. The bindings of the text itself move to lets first, because TLC's parser refuses about 100
	 * nested LETs.
	 */
	private String share(String text, St st, StringBuilder lets) {
		if (atomic(text)) {
			return text;
		}
		Bound own = bindings.getOrDefault(text, new Bound("", text));
		String name = number(st);
		lets.append(own.lets()).append(name).append(" == ").append(own.body()).append(' ');
		return name;
	}

	private String in(StringBuilder lets, String body) {
		if (lets.isEmpty()) {
			return body;
		}
		String text = "(LET " + lets + "IN " + body + ")";
		bindings.put(text, new Bound(lets.toString(), body));
		return text;
	}

	private String ex(Ir.Expr e, St st) {
		if (e instanceof Ir.IntLit i) {
			return i.value() < 0 ? "(" + i.value() + ")" : Long.toString(i.value());
		}
		if (e instanceof Ir.BoolLit b) {
			return b.value() ? "TRUE" : "FALSE";
		}
		if (e instanceof Ir.StrLit s) {
			return quote(s.value());
		}
		if (e instanceof Ir.UndefLit) {
			return "Undef";
		}
		if (e instanceof Ir.SetLit s) {
			return "{" + list(s.elements(), st) + "}";
		}
		if (e instanceof Ir.SeqLit s) {
			return "<<" + list(s.elements(), st) + ">>";
		}
		if (e instanceof Ir.VarRead v) {
			return local(v, st).text();
		}
		if (e instanceof Ir.AttrRead a) {
			return guarded(List.of(a.receiver()), st, t -> cur(st, Names.attr(a.attr())) + "[" + t.get(0) + "]");
		}
		if (e instanceof Ir.ConstRef c) {
			return c.name();
		}
		if (e instanceof Ir.Arith a) {
			String op = switch (a.op()) {
				case ADD -> "+";
				case SUB -> "-";
				case MUL -> "*";
				case DIV -> "UseDiv";
				case MOD -> "UseMod";
			};
			boolean call = a.op() == Ir.ArithOp.DIV || a.op() == Ir.ArithOp.MOD;
			return guarded(List.of(a.a(), a.b()), st, t -> call ? op + "(" + t.get(0) + ", " + t.get(1) + ")" : "(" + t.get(0) + " " + op + " " + t.get(1) + ")");
		}
		if (e instanceof Ir.Compare c) {
			String op = switch (c.op()) {
				case EQ -> "=";
				case NE -> "#";
				case LT -> "<";
				case LE -> "<=";
				case GT -> ">";
				case GE -> ">=";
			};
			return c.op() == Ir.CompareOp.EQ || c.op() == Ir.CompareOp.NE ? "(" + ex(c.a(), st) + " " + op + " " + ex(c.b(), st) + ")"
					: guarded(List.of(c.a(), c.b()), st, t -> "(" + t.get(0) + " " + op + " " + t.get(1) + ")");
		}
		if (e instanceof Ir.BoolOp b) {
			return boolOp(b, st);
		}
		if (e instanceof Ir.IsUndef u) {
			return "(" + ex(u.e(), st) + " = Undef)";
		}
		if (e instanceof Ir.SetOp s) {
			return switch (s.op()) {
				case IN -> {
					String x = ex(s.x(), st);
					yield force(x, guarded(List.of(s.s()), "FALSE", st, t -> "(" + x + " \\in " + t.get(0) + ")"));
				}
				case MINUS -> guarded(List.of(s.s(), s.x()), st, t -> "(" + t.get(0) + " \\ " + t.get(1) + ")");
				case INCLUDING -> {
					String x = ex(s.x(), st);
					yield force(x, guarded(List.of(s.s()), st, t -> "(" + t.get(0) + " \\cup {" + x + "})"));
				}
			};
		}
		if (e instanceof Ir.AnyOf a) {
			String bound = "it__" + a.v().name();
			StringBuilder lets = new StringBuilder();
			String set = undef(a.s(), st) ? share(ex(a.s(), st), st, lets) : ex(a.s(), st);
			String body = bound(a.v(), bound, a.s(), st, () -> truth(a.body(), st));
			String any = "AnyOf({" + bound + " \\in " + set + " : " + body + "}, " + quote(a.where()) + ")";
			return in(lets, undef(a.s(), st) ? "(IF (" + set + ") = Undef THEN Undef ELSE " + any + ")" : any);
		}
		if (e instanceof Ir.Quant q) {
			String bound = "it__" + q.v().name();
			StringBuilder lets = new StringBuilder();
			String set = undef(q.s(), st) ? share(ex(q.s(), st), st, lets) : ex(q.s(), st);
			String body = bound(q.v(), bound, q.s(), st, () -> truth(q.body(), st));
			String quant = quant(q.kind() == Ir.QuantKind.FORALL ? "\\A " : "\\E ", bound, set, body);
			return in(lets, undef(q.s(), st) ? "(IF (" + set + ") = Undef THEN Undef ELSE " + quant + ")" : quant);
		}
		return exU11(e, st);
	}

	private String boolOp(Ir.BoolOp b, St st) {
		if (b.op() == Ir.BoolKind.NOT) {
			return "UNot(" + ex(b.args().get(0), st) + ")";
		}
		if (b.op() == Ir.BoolKind.XOR) {
			return "UXor(" + ex(b.args().get(0), st) + ", " + ex(b.args().get(1), st) + ")";
		}
		if (b.op() == Ir.BoolKind.IMPLIES) {
			return "UOr(UNot(" + ex(b.args().get(0), st) + "), " + ex(b.args().get(1), st) + ")";
		}
		String op = b.op() == Ir.BoolKind.AND ? "UAnd" : "UOr";
		String acc = ex(b.args().get(0), st);
		for (Ir.Expr arg : b.args().subList(1, b.args().size())) {
			acc = op + "(" + acc + ", " + ex(arg, st) + ")";
		}
		return acc;
	}

	private String list(List<Ir.Expr> elements, St st) {
		return elements.stream().map(x -> ex(x, st)).collect(Collectors.joining(", "));
	}
}
