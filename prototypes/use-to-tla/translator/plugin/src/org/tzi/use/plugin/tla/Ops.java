package org.tzi.use.plugin.tla;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.tzi.use.uml.mm.MAggregationKind;
import org.tzi.use.uml.mm.MAssociation;
import org.tzi.use.uml.mm.MAssociationClass;
import org.tzi.use.uml.mm.MAssociationEnd;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MClassInvariant;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MMultiplicity;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.MPrePostCondition;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.expr.VarDecl;
import org.tzi.use.uml.ocl.type.EnumType;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.sys.soil.*;

/**
 * Translates the operations of a USE model with SOIL bodies, under a Settings environment, into a
 * TLA+ specification TLC can check. The state is one record st = [objs, cls, att, lnk] in the
 * shape Translator reads; last records the step that led to it, with the state before the call
 * (pre) that @pre reads. A SOIL body is a function from a configuration (the state and the SOIL
 * variables) to the configuration after it, or Fail when USE would roll the call back; whatever a
 * statement does not assign keeps its value. A precondition is a guard; a postcondition is an
 * invariant over (last.pre, st). Every construct is translated with USE's semantics or refused.
 */
final class Ops {

	private final MModel model;
	private final Settings set;
	private final Translator tr = new Translator();

	/** kind, name, status, construct, detail: one row per step, operation, invariant, postcondition, multiplicity. */
	final List<String[]> report = new ArrayList<>();
	/** TLC invariant operator -> what it checks. */
	final Map<String, String> checks = new LinkedHashMap<>();

	private final Map<MClass, List<String>> pools = new LinkedHashMap<>();
	/** Stored attribute key Owner::name -> attribute, for the attributes the state holds. */
	private final Map<String, MAttribute> attrs = new TreeMap<>();
	private final Map<String, MAssociation> assocs = new TreeMap<>();
	private final StringBuilder defs = new StringBuilder();
	private final Map<MOperation, String> done = new LinkedHashMap<>();
	private final Map<MOperation, Translator.Refusal> refused = new HashMap<>();

	/**
	 * A deliberate bug of the action translation (environment variable TLA_OPS_MUTANT), to show
	 * the behaviour checks can fail. mutated counts the places it changed the translation, so that
	 * a run tells a mutant no model exercises from one the checks miss.
	 */
	static final String MUTANT = System.getenv().getOrDefault("TLA_OPS_MUTANT", "");
	int mutated = 0;

	private boolean mutant(String name) {
		if (!MUTANT.equals(name)) return false;
		mutated++;
		return true;
	}

	/** The call record classes Split made: an invariant marked @tla(at="quiescent") holds when none is open. */
	java.util.Collection<String> callClasses = List.of();

	/**
	 * The labelled operations Split made into call classes, by call class. Their @tla(fair) gives
	 * fairness per call record, as PlusCal's fair process gives it per process.
	 */
	Map<String, MOperation> calledOps = Map.of();

	/** The process operation of class c, when c is a process set (Split keeps the class as its call class), or null. */
	private MOperation process(MClass c) {
		MOperation op = calledOps.get(c.name());
		return op != null && op.isProcess() ? op : null;
	}

	/** The fairness of a called operation: process fairness, or its @tla(fair) annotation. */
	private static String fairOf(MOperation op) {
		if (!op.isProcess()) return op.getAnnotationValue("tla", "fair");
		return op.processFairness().equals("none") ? "" : op.processFairness();
	}

	/** The abstract module of a refinement: no last variable and no checks, only Spec. */
	boolean atomic = false;

	/** The atomic module this split module refines (settings: refines atomic), or null. */
	String refines = null;

	/**
	 * The model's own refinement map (refines atomic, then map C::a = e), or null: each mapped
	 * attribute's abstract value, read in the concrete state with self the object. An attribute
	 * with no map maps to itself.
	 */
	Map<MAttribute, Expression> refineMap = null;

	/** State s with each mapped attribute replaced by its map, read in s. */
	private String mapped(String s) {
		if (refineMap == null || refineMap.isEmpty()) return s;
		List<String> ex = new ArrayList<>();
		tr.begin();
		try {
			for (Map.Entry<MAttribute, Expression> e : refineMap.entrySet())
				ex.add("!.att[" + q(e.getKey().owner().name() + "::" + e.getKey().name()) + "] = [o \\in DOMAIN @ |-> IF o \\in " + s + ".objs THEN "
					+ expr(e.getValue(), s, null, new HashMap<>(Map.of("self", "o"))) + " ELSE Undef]");
		} finally {
			tr.end();
		}
		return "[" + s + " EXCEPT " + String.join(", ", ex) + "]";
	}

	Ops(MModel model, Settings set) {
		this.model = model;
		this.set = set;
		tr.live = true;
	}

	/** The values of the model constants, from the shell's constants command. */
	java.util.Map<String, org.tzi.use.uml.ocl.value.Value> constantValues = java.util.Map.of();

	/**
	 * CONSTANT and ASSUME for the model's constants and assumptions, and the cfg lines that give the
	 * values (cfgConstants). The values are those the shell's constants command gave, so the spec,
	 * the cfg and USE's own run read the same N. A model with constants and no values is refused.
	 */
	private String modelConstants() {
		if (model.constants().isEmpty()) return "";
		List<String> names = new ArrayList<>(model.constants().keySet());
		for (String n : names)
			if (!n.matches("[A-Z][A-Za-z0-9]*"))
				throw new IllegalArgumentException("model constant " + n + ": a TLA+ constant needs a name of letters and digits that starts with an upper-case letter, so it cannot clash with a generated name");
		if (!constantValues.keySet().containsAll(names))
			throw new IllegalArgumentException("the model constants " + String.join(", ", names) + " have no values: give them with the constants command before tlaops");
		StringBuilder b = new StringBuilder("\\* The model constants, valued in the cfg by the constants command.\nCONSTANTS " + String.join(", ", names) + "\n");
		for (String n : names) {
			cfgConstants.append("CONSTANT ").append(n).append(" = ").append(cfgValue(n, constantValues.get(n))).append('\n');
			report.add(row("constant", n, "translated", model.constantType(n).toString(), ""));
		}
		for (Map.Entry<String, org.tzi.use.uml.ocl.expr.Expression> a : model.assumptions().entrySet()) {
			tr.begin();
			try {
				b.append("ASSUME ").append(id(a.getKey())).append(" == ").append(tr.tr(a.getValue(), new HashMap<>())).append(" = TRUE\n");
				report.add(row("assume", a.getKey(), "translated", "", ""));
			} catch (Translator.Refusal r) {
				throw new IllegalArgumentException("assumption " + a.getKey() + " cannot be translated (" + r.construct + "): " + r.getMessage());
			} finally {
				tr.end();
			}
		}
		return b.append('\n').toString();
	}

	private final StringBuilder cfgConstants = new StringBuilder();

	/** A constant's value in the cfg: Integer, Boolean, String, or a Set of them. */
	private static String cfgValue(String name, org.tzi.use.uml.ocl.value.Value v) {
		if (v instanceof org.tzi.use.uml.ocl.value.IntegerValue) return Integer.toString(((org.tzi.use.uml.ocl.value.IntegerValue) v).value());
		if (v instanceof org.tzi.use.uml.ocl.value.BooleanValue) return ((org.tzi.use.uml.ocl.value.BooleanValue) v).isTrue() ? "TRUE" : "FALSE";
		if (v instanceof org.tzi.use.uml.ocl.value.StringValue) return Translator.quote(((org.tzi.use.uml.ocl.value.StringValue) v).value());
		if (v instanceof org.tzi.use.uml.ocl.value.SetValue) {
			List<String> l = new ArrayList<>();
			for (org.tzi.use.uml.ocl.value.Value x : (org.tzi.use.uml.ocl.value.SetValue) v) {
				if (x instanceof org.tzi.use.uml.ocl.value.SetValue) throw new IllegalArgumentException("model constant " + name + ": the cfg cannot hold a set of sets");
				l.add(cfgValue(name, x));
			}
			return "{" + String.join(", ", l) + "}";
		}
		throw new IllegalArgumentException("model constant " + name + ": the cfg cannot hold a value of type " + v.type());
	}

	static String id(String s) {
		return s.replaceAll("[^A-Za-z0-9_]", "_");
	}

	/** A fresh TLA+ name, from the counter the expression translator uses too. */
	private String fresh(String p) {
		return tr.fresh(p);
	}

	private static String q(String s) {
		return Translator.quote(s);
	}

	// ---------------------------------------------------------------- the module

	String module(String name) {
		Map<String, MClass> byName = new TreeMap<>();
		for (MClass c : model.classes()) byName.put(c.name(), c);
		for (String c : set.objects.keySet())
			if (!byName.containsKey(c)) throw new IllegalArgumentException("settings: no class " + c);
		List<String> consts = new ArrayList<>();
		for (MClass c : byName.values()) {
			int n = set.objects.getOrDefault(c.name(), 0);
			if (n == 0) continue;
			if (c.isAbstract() || c instanceof MAssociationClass)
				throw new IllegalArgumentException("settings: objects of " + c.name() + ", an abstract class or an association class");
			List<String> p = new ArrayList<>();
			for (int i = 1; i <= n; i++) p.add("O_" + c.name() + i);
			pools.put(c, p);
			consts.addAll(p);
		}
		StringBuilder m = new StringBuilder("---- MODULE " + name + " ----\n");
		m.append(TlaCommand.prelude()).append('\n');
		m.append("\\* Fail: the call is rolled back (a failed precondition, or a statement USE refuses).\n");
		m.append("\\* Unset: the result variable before the body assigns it.\nCONSTANTS Fail, Unset\n");
		m.append(modelConstants());
		if (!consts.isEmpty()) m.append("\\* The object pools, one per class (settings: objects).\nCONSTANTS ").append(String.join(", ", consts)).append('\n');
		for (Map.Entry<MClass, List<String>> e : pools.entrySet())
			m.append("Pool_").append(e.getKey().name()).append(" == {").append(String.join(", ", e.getValue())).append("}\n");
		m.append("AllObjs == ").append(pools.isEmpty() ? "{}" : String.join(" \\cup ", poolNames(pools.keySet()))).append('\n');
		StringBuilder cls = new StringBuilder();
		for (Map.Entry<MClass, List<String>> e : pools.entrySet())
			cls.append(cls.length() == 0 ? "" : " @@ ").append("[o \\in Pool_").append(e.getKey().name()).append(" |-> ").append(q(e.getKey().name())).append("]");
		m.append("ClassOf == ").append(cls.length() == 0 ? "[o \\in {} |-> \"\"]" : cls).append("\n\n");

		// The state: the stored attributes of the classes with a pool, the plain associations.
		for (MClass c : model.classes())
			for (MAttribute a : c.attributes()) {
				if (a.isDerived() || pool(c).isEmpty()) continue;
				try {
					Translator.kind(a.type());
				} catch (Translator.Refusal r) {
					report.add(row("attribute", c.name() + "::" + a.name(), "not in state", r.construct, r.getMessage()));
					continue;
				}
				attrs.put(c.name() + "::" + a.name(), a);
			}
		for (MAssociation as : model.associations()) {
			String why = plainAssociation(as);
			if (why == null) assocs.put(as.name(), as);
			else report.add(row("association", as.name(), "not in state", why, ""));
		}
		StringBuilder att = new StringBuilder();
		for (Map.Entry<String, MAttribute> e : attrs.entrySet())
			att.append(att.length() == 0 ? "" : " @@ ").append(q(e.getKey())).append(" :> [o \\in ").append(poolExpr((MClass) e.getValue().owner()))
					.append(" |-> Undef]");
		StringBuilder lnk = new StringBuilder();
		for (String a : assocs.keySet()) lnk.append(lnk.length() == 0 ? "" : " @@ ").append(q(a)).append(" :> {}");
		m.append(set.init == null ? "InitState" : "EmptyState").append(" == [objs |-> {}, cls |-> ClassOf, att |-> ").append(att.length() == 0 ? "[x \\in {} |-> 0]" : "(" + att + ")")
				.append(", lnk |-> ").append(lnk.length() == 0 ? "[x \\in {} |-> {}]" : "(" + lnk + ")").append("]\n\n");

		// Creation, with init expressions, and the value domains.
		StringBuilder creation = new StringBuilder();
		for (MClass c : pools.keySet()) {
			try {
				creation.append(newObject(c));
			} catch (Translator.Refusal r) {
				refusedNew.put(c, r);
			}
		}

		String init = set.init == null ? "" : initState(set.init);

		// Steps.
		List<String> next = new ArrayList<>();
		Set<String> refusedSteps = new java.util.HashSet<>(); // the classes with a refused step: ENABLED of their process would miss a disjunct
		List<String> fair = new ArrayList<>();
		Set<MOperation> fairOps = new java.util.HashSet<>();
		Map<String, List<String>> perRecord = new TreeMap<>(); // call class -> its steps on one record self
		StringBuilder actions = new StringBuilder();
		for (Settings.Step s : set.steps) {
			try {
				String[] a = step(s);
				actions.append(a[0]);
				next.add(a[1]);
				report.add(row("step", s.toString().substring(5), "translated", "", ""));
				if (calledOps.containsKey(s.cls) && a.length > 2 && (!calledOps.get(s.cls).isProcess() || s.op.startsWith(calledOps.get(s.cls).name() + "_"))) perRecord.computeIfAbsent(s.cls, k -> new ArrayList<>()).add(a[2]);
				MOperation fop = s.op == null ? null : model.getClass(s.cls).operation(s.op, true);
				if (fop != null) stepsOf.computeIfAbsent(fop, k -> new ArrayList<>()).add(a[1]);
				String f = fop == null ? "" : fop.getAnnotationValue("tla", "fair");
				if (f.equals("weak") || f.equals("strong")) {
					fair.add((f.equals("weak") ? "WF_vars(" : "SF_vars(") + a[1] + ")");
					fairOps.add(fop);
					report.add(row("fairness", s.toString().substring(5), "translated", "@tla(fair=\"" + f + "\")", ""));
				}
			} catch (Translator.Refusal r) {
				report.add(row("step", s.toString().substring(5), "refused", r.construct, r.getMessage()));
				refusedSteps.add(s.cls);
			}
		}
		for (Map.Entry<String, MOperation> e : new TreeMap<>(calledOps).entrySet()) {
			String f = fairOf(e.getValue()), what = e.getValue().isProcess() ? (f.equals("weak") ? "fair process" : "fair+ process") : "@tla(fair=\"" + f + "\")";
			if (f.isEmpty()) continue;
			if (!f.equals("weak") && !f.equals("strong")) report.add(row("fairness", qn(e.getValue()), "refused", what, "fair is weak or strong"));
			else if (!perRecord.containsKey(e.getKey()))
				report.add(row("fairness", qn(e.getValue()), "refused", what, "no translated step of the settings calls this operation"));
			else {
				fair.add("\\A self \\in " + (e.getValue().isProcess() ? "ProcSet_" : "Pool_") + e.getKey() + " : " + (f.equals("weak") ? "WF_vars(" : "SF_vars(") + String.join(" \\/ ", perRecord.get(e.getKey())) + ")");
				report.add(row("fairness", qn(e.getValue()), "translated", what, (e.getValue().isProcess() ? "per process of " : "per call record of ") + e.getKey()));
			}
		}
		for (String q : set.contracts) {
			String[] cq = q.split("::");
			MClass cc = model.getClass(cq[0]);
			MOperation op = cc == null ? null : cc.operation(cq[1], true);
			if (op == null) {
				report.add(row("contract", q, "refused", "settings: no operation", q));
				continue;
			}
			try {
				contract(op);
				report.add(row("contract", qn(op), "translated", "", ""));
			} catch (Translator.Refusal r) {
				report.add(row("contract", qn(op), "refused", r.construct, r.getMessage()));
			}
		}
		for (Map.Entry<MOperation, String> e : done.entrySet()) report.add(row("operation", qn(e.getKey()), "translated", "", ""));
		for (Map.Entry<MOperation, Translator.Refusal> e : refused.entrySet())
			report.add(row("operation", qn(e.getKey()), "refused", e.getValue().construct, e.getValue().getMessage()));

		// Invariants, multiplicities and postconditions, checked where the settings say.
		String mark = mark();
		StringBuilder inv = new StringBuilder();
		List<MClassInvariant> invs = new ArrayList<>();
		for (MClassInvariant i : model.getClassInvariantsIncludingImports()) if (i.isActive()) invs.add(i);
		boolean quiescent = false;
		for (MClassInvariant i : invs) {
			String n = "Inv_" + id(i.cls().name() + "_" + i.name());
			if (set.skip.contains(i.qualifiedName())) {
				report.add(row("invariant", i.qualifiedName(), "skipped", "settings", ""));
				continue;
			}
			String at = i.getAnnotationValue("tla", "at");
			if (!at.isEmpty() && !at.equals("quiescent")) {
				report.add(row("invariant", i.qualifiedName(), "refused", "@tla(at=\"" + at + "\")", "only at=\"quiescent\" is known"));
				continue;
			}
			Translator.Unit u = tr.begin();
			try {
				tr.cur = "s";
				tr.pre = null;
				tr.processSteps = new TreeMap<>();
				for (Map.Entry<String, MOperation> e : calledOps.entrySet())
					if (e.getValue().isProcess() && perRecord.containsKey(e.getKey()) && !refusedSteps.contains(e.getKey())) tr.processSteps.put(e.getKey(), perRecord.get(e.getKey()));
				String body;
				try {
					body = tr.invariant(i);
				} finally {
					tr.processSteps = null;
				}
				String check = n + "_value(st) = TRUE";
				if (!at.isEmpty()) {
					if (!quiescent) {
						List<String> open = new ArrayList<>();
						for (String c : callClasses) open.add("\\A o \\in DOMAIN st.att[\"" + c + "::pc\"] : st.att[\"" + c + "::pc\"][o] \\in {Undef, \"done\"}");
						inv.append("\\* No call is open: every call record is idle or done.\nQuiescent == ").append(open.isEmpty() ? "TRUE" : String.join(" /\\ ", open)).append("\n\n");
						quiescent = true;
					}
					check = "(Quiescent => " + check + ")";
				}
				inv.append("\\* ").append(i.qualifiedName()).append(at.isEmpty() ? "" : ", checked when no call is open").append('\n').append(n).append("_value(s) == ").append(body).append('\n');
				inv.append(n).append(" == ").append(mark).append(check).append("\n\n");
				checks.put(n, "invariant " + i.qualifiedName());
				report.add(row("invariant", i.qualifiedName(), "translated", "", ""));
			} catch (Translator.Refusal r) {
				report.add(row("invariant", i.qualifiedName(), "refused", r.construct, r.getMessage()));
			} finally {
				tr.end();
			}
		}
		for (MAssociation as : model.associations()) multiplicity(as, mark, inv);
		List<MOperation> withPosts = new ArrayList<>(done.keySet());
		for (MOperation op : contracts.keySet()) if (!done.containsKey(op)) withPosts.add(op);
		for (MOperation op : withPosts) {
			inv.append(postText.get(op));
			for (String[] c : postChecks.get(op)) {
				if (c[0] != null) checks.put(c[0], "postcondition " + c[1]);
				report.add(row("postcondition", c[1], c[0] == null ? "skipped" : "translated", c[0] == null ? "settings" : "", ""));
			}
		}

		StringBuilder prop = temporal(fairOps);
		fairness = !fair.isEmpty();

		m.append(tr.opDefs.isEmpty() ? "" : "\\* Query operations.\n");
		for (String d : tr.opDefs.values()) m.append(d).append('\n');
		m.append(creation).append(defs).append(init);
		for (MClass c : pools.keySet())
			if (process(c) != null)
				m.append("\\* The processes of ").append(c.name()).append("::").append(process(c).name()).append(": its instances in the initial state, fixed as PlusCal's process set.\n")
						.append("ProcSet_").append(c.name()).append(" == {o \\in InitState.objs : InitState.cls[o] \\in ").append(Translator.classSet(c)).append("}\n\n");
		List<String> allDone = new ArrayList<>();
		for (MClass c : pools.keySet())
			if (process(c) != null) allDone.add("\\A self \\in ProcSet_" + c.name() + " : st.att[" + q(c.name() + "::pc") + "][self] = " + q(Split.DONE));
		m.append(atomic ? "VARIABLES st\nvars == <<st>>\n\n" : "VARIABLES st, last\nvars == <<st, last>>\n\n");
		m.append(atomic ? "Init == st = " + mapped("InitState") + "\n\n" : "Init == st = InitState /\\ last = [step |-> \"none\", op |-> \"none\"]\n\n");
		m.append(atomic ? actions.toString().replaceAll("(?m)^  /\\\\ last' = .*\n", "") : actions);
		if (!allDone.isEmpty())
			m.append("\\* Every process is done: a stuttering step, as PlusCal's Terminating, so that termination is no deadlock.\nTerminating ==\n  /\\ ")
					.append(String.join("\n  /\\ ", allDone)).append("\n  /\\ UNCHANGED vars\n\n");
		m.append("Next ==\n").append(next.isEmpty() ? "  FALSE /\\ UNCHANGED vars  \\* no step translated\n" : "  \\/ " + String.join("\n  \\/ ", next) + "\n")
				.append(allDone.isEmpty() ? "" : "  \\/ Terminating\n");
		m.append("\nSpec == Init /\\ [][Next]_vars").append(atomic || fair.isEmpty() ? "" : "\n  /\\ " + String.join("\n  /\\ ", fair)).append("\n\n");
		if (atomic) return m.append("====\n").toString();
		m.append(inv).append(prop);
		if (refines != null) m.append(refinement());
		String bound = bound();
		if (bound != null) m.append("\\* Settings: bound. States beyond it are not explored.\nBound == ").append(bound).append("\n\n");
		if (set.symmetry && !pools.isEmpty())
			m.append("Sym == ").append(String.join(" \\cup ", perms())).append("\n\n");
		boolean live = !props.isEmpty() || refines != null;
		useAction = configKey(m, "action_constraint", "actionConstraint", "ActionConstraint", set.actionConstraint, live);
		useView = configKey(m, "view", "view", "View", set.view, live);
		if (set.checkDeadlock) report.add(row("property", "check_deadlock", "translated", "@tla(checkDeadlock=\"true\")", "CHECK_DEADLOCK TRUE"));
		m.append("====\n");
		cfg = cfg(consts, bound != null);
		return m.toString();
	}

	String cfg;
	private boolean useAction, useView;

	/** An ACTION_CONSTRAINT or VIEW: its operator, unless TLC's liveness check would be unsound with it. */
	private boolean configKey(StringBuilder m, String name, String key, String op, String expr, boolean live) {
		if (expr == null) return false;
		String what = "@tla(" + key + "=\"" + expr + "\")";
		if (live) {
			report.add(row("property", name, "refused", what, "settings: " + key + " is unsound for liveness in TLC, and the model has a property or refines atomic"));
			return false;
		}
		if (key.equals("view") && !checks.isEmpty()) { // TLC skips the invariants of a state whose view it has seen (tlc.md rule 6)
			report.add(row("property", name, "refused", what, "settings: TLC does not check an invariant on a state whose view it has already seen, and the model checks "
					+ String.join(", ", checks.keySet()) + " (" + String.join(", ", checks.values()) + ")"));
			return false;
		}
		m.append("\\* ").append(what).append(", the TLA+ text as written\n").append(op).append(" == ").append(expr).append("\n\n");
		report.add(row("property", name, "translated", what, name.toUpperCase() + " " + op));
		return true;
	}

	/** The temporal properties, PROPERTY operators of the cfg. */
	private final List<String> props = new ArrayList<>();
	private boolean fairness;
	/** The translated steps of each operation, for the angle form of @tla(angle="true"). */
	private final Map<MOperation, List<String>> stepsOf = new java.util.HashMap<>();

	/**
	 * The @tla annotations of the operations other than fair on a step: a Boolean query operation
	 * without parameters marked property="always"|"eventually"|"infinitelyOften", or leadsTo="q",
	 * gives a PROPERTY over every object of its class. The quantifier ranges over the pool, a
	 * constant superset of the objects a run can create, and an object is judged from its creation
	 * on; no step destroys an object, so an object that exists keeps existing. Anything else is
	 * refused in the report.
	 */
	private StringBuilder temporal(Set<MOperation> fairOps) {
		StringBuilder b = new StringBuilder();
		Map<String, MClass> byName = new TreeMap<>();
		for (MClass c : model.classes()) byName.put(c.name(), c);
		for (MClass c : byName.values())
			for (MOperation op : c.operations()) {
				if (op.getAnnotation("tla") == null) continue;
				Map<String, String> vs = new TreeMap<>(op.getAnnotation("tla").getValues());
				for (Map.Entry<String, String> kv : vs.entrySet()) {
					String k = kv.getKey(), v = kv.getValue(), what = "@tla(" + k + "=\"" + v + "\")";
					if (Settings.environmentKey(k)) continue; // Settings.annotations() read it
					try {
						if (k.equals("fair")) {
							if (!v.equals("weak") && !v.equals("strong")) throw new Translator.Refusal(what, "fair is weak or strong");
							if (!fairOps.contains(op)) throw new Translator.Refusal(what, "no translated step of the settings calls this operation");
							continue;
						}
						if (k.equals("angle")) {
							if (!v.equals("true")) throw new Translator.Refusal(what, "angle takes the value \"true\"");
							if (calledOps.containsValue(op)) throw new Translator.Refusal(what, "angle on a labelled operation is not translated");
							if (!stepsOf.containsKey(op)) throw new Translator.Refusal(what, "no translated step of the settings calls this operation");
							if (set.symmetry || bound() != null) throw new Translator.Refusal(what, "settings: symmetry and bound are unsound for liveness in TLC");
							String n = id("Prop_" + c.name() + "_" + op.name() + "_angle");
							b.append("\\* ").append(qn(op)).append(", ").append(what).append(": a step of the operation that changes the variables happens infinitely often\n")
									.append(n).append(" == []<><<(").append(String.join(" \\/ ", stepsOf.get(op))).append(")>>_st\n\n");
							props.add(n);
							report.add(row("fairness", qn(op), "translated", what, "[]<><<A>>_st"));
							continue;
						}
						if (!k.equals("property") && !k.equals("leadsTo")) throw new Translator.Refusal(what, "unknown key: the keys of an operation are fair, property, leadsTo, angle, step, calls, contract and param_p");
						if (k.equals("property") && !List.of("always", "eventually", "infinitelyOften").contains(v))
							throw new Translator.Refusal(what, "property is always, eventually or infinitelyOften");
						String q = stateQuery(c, op, what);
						String n = id("Prop_" + c.name() + "_" + op.name() + "_" + k), alive = "o \\in st.objs";
						String held = "(" + alive + " /\\ " + q + "(st, o) = TRUE)", f;
						if (k.equals("leadsTo")) {
							MOperation to = c.operation(v, true);
							if (to == null) throw new Translator.Refusal(what, "no operation " + v + " in " + c.name());
							f = held + " ~> (" + alive + " /\\ " + stateQuery(c, to, what) + "(st, o) = TRUE)";
						} else f = v.equals("always") ? "[](" + alive + " => " + q + "(st, o) = TRUE)"
								: "[](" + alive + " => " + (v.equals("eventually") ? "<>" : "[]<>") + held + ")";
						if (set.symmetry || bound() != null) throw new Translator.Refusal(what, "settings: symmetry and bound are unsound for liveness in TLC");
						b.append("\\* ").append(qn(op)).append(", ").append(what).append(", for every object of ").append(c.name()).append(" from its creation on\n")
								.append(n).append(" == \\A o \\in {x \\in AllObjs : ClassOf[x] \\in ").append(Translator.classSet(c)).append("} : ").append(f).append("\n\n");
						props.add(n);
						report.add(row("property", qn(op), "translated", what, ""));
					} catch (Translator.Refusal r) {
						report.add(row(k.equals("fair") ? "fairness" : "property", qn(op), "refused", r.construct, r.getMessage()));
					}
				}
			}
		return b;
	}

	/** The TLA+ operator of a Boolean query without parameters that no subclass overrides. */
	private String stateQuery(MClass c, MOperation q, String what) {
		if (!q.hasExpression()) throw new Translator.Refusal(what, q.name() + " is not a query operation with an OCL body");
		if (!q.paramNames().isEmpty()) throw new Translator.Refusal(what, q.name() + " has parameters");
		if (!q.hasResultType() || !q.resultType().isTypeOfBoolean()) throw new Translator.Refusal(what, q.name() + " is not Boolean");
		for (MClass d : c.allChildren())
			if (d.operation(q.name(), true) != q) throw new Translator.Refusal(what, q.name() + " is overridden in " + d.name());
		tr.begin();
		try {
			return tr.operation(q);
		} finally {
			tr.end();
		}
	}

	/**
	 * Refines: the objects of the atomic model, read in this state, follow the atomic spec. The
	 * mapping hides the call records, so a step that changes only them is a stuttering step, and
	 * a call takes effect, as one atomic step, at the segment that writes the objects.
	 */
	private String refinement() {
		String a = "AtomicBase";
		return "\\* Refinement (settings: refines atomic): the objects of " + refines + ", read in this state, follow its Spec.\n"
				+ a + " == INSTANCE " + refines + "\n"
				+ "AbsSt == [objs |-> st.objs \\cap " + a + "!AllObjs, cls |-> [o \\in " + a + "!AllObjs |-> st.cls[o]],\n"
				+ "          att |-> [k \\in DOMAIN " + a + "!InitState.att |-> [o \\in DOMAIN " + a + "!InitState.att[k] |-> st.att[k][o]]],\n"
				+ "          lnk |-> [k \\in DOMAIN " + a + "!InitState.lnk |-> st.lnk[k]]]\n"
				+ (refineMap == null ? "" : "\\* The model's map (refines atomic): each mapped attribute is its map, read in this state.\nAbsMapped == " + mapped("AbsSt") + "\n")
				+ "Atomic == INSTANCE " + refines + " WITH st <- " + (refineMap == null ? "AbsSt" : "AbsMapped") + "\n"
				+ "Refines == Atomic!Spec\n\n";
	}

	private final Map<MClass, Translator.Refusal> refusedNew = new HashMap<>();

	/**
	 * What a trace tool needs to read and write the values of this spec (types.tsv): the pools, the
	 * classes and enumerations, the stored attributes and associations of the state with their
	 * types, the parameters and results of the translated operations and contracts, every
	 * operation the model declares (body, query or none), and the precondition each PreC_
	 * operator checks. Call after module().
	 */
	String types() {
		StringBuilder t = new StringBuilder("kind\tname\tindex\tdetail\ttype\n");
		for (Map.Entry<MClass, List<String>> e : pools.entrySet())
			t.append("pool\t").append(e.getKey().name()).append("\t\t").append(String.join(" ", e.getValue())).append("\t\n");
		Map<String, MClass> byName = new TreeMap<>();
		for (MClass c : model.classes()) byName.put(c.name(), c);
		for (MClass c : byName.values()) {
			List<String> ps = new ArrayList<>();
			for (MClass p : c.allParents()) ps.add(p.name());
			java.util.Collections.sort(ps);
			t.append("class\t").append(c.name()).append("\t\t").append(String.join(" ", ps)).append('\t').append(c.isAbstract() ? "abstract" : "")
					.append('\n');
		}
		Map<String, EnumType> enums = new TreeMap<>();
		for (EnumType e : model.enumTypes()) enums.put(e.name(), e);
		for (EnumType e : enums.values())
			t.append("enum\t").append(e.name()).append("\t\t").append(String.join(" ", e.getLiterals())).append("\t\n");
		for (Map.Entry<String, MAttribute> e : attrs.entrySet())
			t.append("attribute\t").append(e.getKey()).append("\t\t\t").append(e.getValue().type()).append('\n');
		for (Map.Entry<String, MAssociation> e : assocs.entrySet()) {
			List<String> ends = new ArrayList<>();
			for (MAssociationEnd end : e.getValue().associationEnds()) ends.add(end.cls().name());
			t.append("association\t").append(e.getKey()).append("\t\t").append(String.join(" ", ends)).append("\t\n");
		}
		Set<MOperation> ops = new java.util.LinkedHashSet<>(done.keySet());
		ops.addAll(contracts.keySet());
		for (MOperation op : ops) {
			t.append("operation\t").append(qn(op)).append("\t\t").append(done.containsKey(op) ? "body" : "contract").append("\t\n");
			for (int i = 0; i < op.paramList().size(); i++) {
				VarDecl d = op.paramList().varDecl(i);
				t.append("param\t").append(qn(op)).append('\t').append(i + 1).append('\t').append(d.name()).append('\t').append(d.type()).append('\n');
			}
			if (op.hasResultType()) t.append("result\t").append(qn(op)).append("\t\t\t").append(op.resultType()).append('\n');
		}
		for (MClass c : byName.values())
			for (MOperation op : c.operations())
				t.append("declared\t").append(qn(op)).append("\t\t").append(op.hasStatement() ? "body" : op.hasExpression() ? "query" : "none")
						.append("\t\n");
		for (Map.Entry<String, String> e : preNames.entrySet())
			t.append("pre\t").append(e.getKey()).append("\t\t").append(e.getValue()).append("\t\n");
		return t.toString();
	}

	private String cfg(List<String> consts, boolean bound) {
		StringBuilder c = new StringBuilder("CONSTANT Undef = Undef\nCONSTANT Fail = Fail\nCONSTANT Unset = Unset\n");
		for (String o : consts) c.append("CONSTANT ").append(o).append(" = ").append(o).append('\n');
		c.append(cfgConstants);
		c.append(fairness ? "SPECIFICATION Spec\n" : "INIT Init\nNEXT Next\n"); // INIT and NEXT would drop the fairness of Spec
		for (String n : checks.keySet()) c.append("INVARIANT ").append(n).append('\n');
		for (String n : props) c.append("PROPERTY ").append(n).append('\n');
		if (refines != null) c.append("PROPERTY Refines\n");
		if (bound) c.append("CONSTRAINT Bound\n");
		if (set.symmetry && !pools.isEmpty()) c.append("SYMMETRY Sym\n");
		if (useAction) c.append("ACTION_CONSTRAINT ActionConstraint\n");
		if (useView) c.append("VIEW View\n");
		c.append(set.checkDeadlock ? "CHECK_DEADLOCK TRUE\n" : "CHECK_DEADLOCK FALSE\n");
		return c.toString();
	}

	private List<String> perms() {
		List<String> l = new ArrayList<>();
		for (MClass c : pools.keySet()) l.add("Permutations(Pool_" + c.name() + ")");
		return l;
	}

	private static List<String> poolNames(Set<MClass> cs) {
		List<String> l = new ArrayList<>();
		for (MClass c : cs) l.add("Pool_" + c.name());
		return l;
	}

	private static String[] row(String kind, String name, String status, String construct, String detail) {
		return new String[] { kind, name, status, construct, detail.replace('\t', ' ').replace('\n', ' ') };
	}

	private static String qn(MOperation op) {
		return op.cls().name() + "::" + op.name();
	}

	/** The pool objects of c and of its subclasses. */
	private List<String> pool(MClass c) {
		List<String> l = new ArrayList<>();
		for (Map.Entry<MClass, List<String>> e : pools.entrySet())
			if (e.getKey() == c || e.getKey().isSubClassifierOf(c)) l.addAll(e.getValue());
		return l;
	}

	private String poolExpr(MClass c) {
		return "{" + String.join(", ", pool(c)) + "}";
	}

	/** null when the association is one whose links are a set of tuples the actions can change; else why not. */
	private static String plainAssociation(MAssociation as) {
		if (as instanceof MAssociationClass) return "association class";
		if (as.hasQualifiedEnds()) return "qualified association";
		if (as.isOrdered()) return "ordered association";
		if (as.isDerived()) return "derived association";
		if (as.isUnion() || !as.getSubsets().isEmpty() || !as.getSubsettedBy().isEmpty() || !as.getRedefinedBy().isEmpty()
				|| !as.getRedefines().isEmpty())
			return "subsets/union/redefines association";
		if (!as.allChildren().isEmpty() || !as.allParents().isEmpty()) return "association generalization";
		for (MAssociationEnd e : as.associationEnds())
			if (e.isDerived() || e.isUnion() || !e.getSubsettingEnds().isEmpty() || !e.getRedefiningEnds().isEmpty())
				return "subsets/union/redefines association";
		if (as.aggregationKind() != MAggregationKind.NONE) return "aggregation or composition";
		return null;
	}

	private String mark() {
		switch (set.invariants) {
		case "every-state": return "";
		case "after-calls": return "last.step # \"new\" => ";
		default:
			List<String> ops = new ArrayList<>();
			for (String o : set.after) ops.add(q(o));
			return "(last.step = \"none\" \\/ last.op \\in {" + String.join(", ", ops) + "}) => ";
		}
	}

	// ---------------------------------------------------------------- multiplicities

	/** USE's structure check of a binary association (MSystemState.validateBinaryAssociations). */
	private void multiplicity(MAssociation as, String mark, StringBuilder inv) {
		List<MAssociationEnd> ends = as.associationEnds();
		if (!assocs.containsKey(as.name()) || ends.size() != 2) {
			for (MAssociationEnd e : ends)
				report.add(row("multiplicity", as.name() + "::" + e.nameAsRolename(), "refused",
						assocs.containsKey(as.name()) ? "multiplicity of an n-ary association" : "structure check of a non-plain association", ""));
			return;
		}
		for (int k = 0; k < 2; k++) {
			MAssociationEnd from = ends.get(k), to = ends.get(1 - k);
			String key = as.name() + "::" + to.nameAsRolename();
			if (set.skip.contains(key)) {
				report.add(row("multiplicity", key, "skipped", "settings", ""));
				continue;
			}
			String n = "Mult_" + id(as.name() + "_" + to.nameAsRolename());
			List<String> ranges = new ArrayList<>();
			for (MMultiplicity.Range r : to.multiplicity().getRanges())
				ranges.add(r.getUpper() == MMultiplicity.MANY ? "n >= " + r.getLower()
						: "(n >= " + r.getLower() + " /\\ n <= " + (r.getUpper() + (mutant("mult") ? 1 : 0)) + ")"); // mult: an upper bound one too high
			inv.append("\\* ").append(as.name()).append(": each ").append(from.cls().name()).append(" has ").append(to.multiplicity())
					.append(" ").append(to.nameAsRolename()).append("\n");
			inv.append(n).append(" == ").append(mark).append("\\A o \\in {x \\in st.objs : st.cls[x] \\in ").append(Translator.classSet(from.cls()))
					.append("} :\n  LET n == Cardinality({l[").append(2 - k).append("] : l \\in {l \\in st.lnk[").append(q(as.name()))
					.append("] : l[").append(k + 1).append("] = o}}) IN ").append(String.join(" \\/ ", ranges)).append("\n\n");
			checks.put(n, "multiplicity " + key);
			report.add(row("multiplicity", key, "translated", "", ""));
		}
	}

	// ---------------------------------------------------------------- expressions

	private String expr(Expression e, String state, String preState, Map<String, String> env) {
		String sc = tr.cur, sp = tr.pre;
		tr.cur = state;
		tr.pre = preState;
		try {
			return tr.tr(e, env);
		} finally {
			tr.cur = sc;
			tr.pre = sp;
		}
	}

	/** The environment of the SOIL variables of configuration c. */
	private static Map<String, String> envOf(String c, Set<String> vars) {
		Map<String, String> env = new HashMap<>();
		for (String v : vars) env.put(v, c + ".v_" + v);
		return env;
	}

	// ---------------------------------------------------------------- objects

	/** New_C(s, p): s with p, a fresh object of C, its attributes undefined or set by their init
	 * expressions in model order, each evaluated in the state the previous ones left (MObjectState.initialize). */
	private String newObject(MClass c) {
		if (!c.getAllOwnedProtocolStateMachines().isEmpty()) throw new Translator.Refusal("class with a protocol state machine", c.name());
		List<MAttribute> init = new ArrayList<>();
		for (MAttribute a : c.allAttributes()) if (a.getInitExpression().isPresent()) init.add(a);
		if (!init.isEmpty() && mutant("init")) init.clear(); // init: the init expressions are not applied
		init.sort((x, y) -> Integer.compare(x.getPositionInModel(), y.getPositionInModel()));
		String objs = mutant("frame-objs") ? "{p}" : "@ \\cup {p}"; // frame-objs: the other objects are forgotten
		StringBuilder b = new StringBuilder("\\* new " + c.name() + "\nNew_" + c.name() + "(s, p) ==\n  LET s0 == [s EXCEPT !.objs = " + objs + "] IN\n");
		String prev = "s0";
		Translator.Unit u = tr.begin();
		try {
			for (MAttribute a : init) {
				String key = ((MClass) a.owner()).name() + "::" + a.name();
				if (!attrs.containsKey(key)) throw new Translator.Refusal("init of an attribute the state does not hold", key);
				Map<String, String> env = new HashMap<>();
				env.put("self", "p");
				String v = expr(a.getInitExpression().get(), prev, null, env);
				String nx = fresh("s");
				b.append("  LET ").append(nx).append(" == [").append(prev).append(" EXCEPT !.att[").append(q(key)).append("][p] = ").append(v)
						.append("] IN\n");
				prev = nx;
			}
		} finally {
			tr.end();
		}
		return b.append("  ").append(prev).append("\n\n").toString();
	}

	/**
	 * InitState for "init C::op": a new C on the empty state, then C::op on it, by the same
	 * translation as a step's body. The object is a fixed member of C's pool, so Init has one
	 * state. An ASSUME makes TLC stop when the body fails (a false precondition, or a statement
	 * USE refuses). Anything the translator cannot translate is refused, and no spec is written.
	 */
	private String initState(String init) {
		String cn = init.substring(0, init.indexOf("::")), on = init.substring(init.indexOf("::") + 2);
		try {
			MClass c = model.getClass(cn);
			if (c == null) throw new Translator.Refusal("no class", cn);
			if (!pools.containsKey(c)) throw new Translator.Refusal("class without objects", cn + ": init creates one " + cn + " and runs " + on + " on it");
			if (refusedNew.containsKey(c)) throw refusedNew.get(c);
			MOperation op = c.operation(on, true);
			if (op == null) throw new Translator.Refusal("no operation", init);
			if (!op.paramList().isEmpty()) throw new Translator.Refusal("init operation with parameters", qn(op));
			operation(op);
			if (nondet.contains(op)) throw new Translator.Refusal("either or with in the init operation", qn(op));
			return "\\* The initial state (settings: init " + init + "): a new " + cn + ", then " + qn(op) + " on it.\n"
					+ "InitObj == CHOOSE x \\in Pool_" + cn + " : TRUE\n"
					+ "InitRun == Run_" + done.get(op) + "(New_" + cn + "(EmptyState, InitObj), InitObj)\n"
					+ "ASSUME InitRun # Fail\n"
					+ "InitState == InitRun.s\n\n";
		} catch (Translator.Refusal r) {
			throw new IllegalArgumentException("init " + init + " refused: " + r.getMessage());
		}
	}

	// ---------------------------------------------------------------- steps

	private String[] step(Settings.Step s) {
		MClass c = model.getClass(s.cls);
		if (c == null) throw new Translator.Refusal("settings: no class", s.cls);
		if (pool(c).isEmpty()) throw new Translator.Refusal("class without objects", s.cls);
		String tag = id(s.kind + "_" + s.cls + (s.op == null ? "" : "_" + s.op));
		if (s.kind.equals("new")) {
			if (refusedNew.containsKey(c)) throw refusedNew.get(c);
			if (!pools.containsKey(c)) throw new Translator.Refusal("new of a class without pool", c.name());
			String a = "\\* step new " + c.name() + "\nStep_" + tag + "(p) ==\n  /\\ st' = New_" + c.name() + "(st, p)\n"
					+ "  /\\ last' = [step |-> \"new\", op |-> " + q("new " + c.name()) + ", self |-> p, args |-> <<>>, pre |-> st]\n\n";
			return new String[] { a, "\\E p \\in Pool_" + c.name() + " \\ st.objs : Step_" + tag + "(p)" };
		}
		MOperation op = c.operation(s.op, true);
		if (op == null) throw new Translator.Refusal("settings: no operation", s.cls + "::" + s.op);
		if (s.kind.equals("new-call") && !pools.containsKey(c)) throw new Translator.Refusal("new of a class without pool", c.name());
		if (s.kind.equals("new-call") && refusedNew.containsKey(c)) throw refusedNew.get(c);
		// USE runs the operation the runtime class resolves (MObjectOperationCallStatement).
		List<MClass> classes = new ArrayList<>(s.kind.equals("new-call") ? List.of(c) : concrete(c));
		Map<MOperation, Set<String>> impls = new LinkedHashMap<>();
		for (MClass k : classes) {
			MOperation impl = k.operation(s.op, true);
			if (impl != op && mutant("dispatch")) impl = op; // dispatch: an override is not run
			impls.computeIfAbsent(impl, z -> new TreeSet<>()).add(k.name());
		}
		for (MOperation impl : impls.keySet()) operation(impl);
		List<String> ps = new ArrayList<>(op.paramNames());
		List<String> doms = new ArrayList<>();
		for (int i = 0; i < ps.size(); i++) doms.add(domain(op, i, s.kind.equals("new-call") ? "s1" : "st"));
		String args = ps.isEmpty() ? "" : ", " + String.join(", ", argNames(ps));
		boolean nd = impls.keySet().stream().anyMatch(nondet::contains); // a body with either or with: Run_ is a set of results
		if (nd && !s.kind.equals("call")) throw new Translator.Refusal("either or with in a step that creates its receiver", s.cls + "::" + s.op);
		StringBuilder disp = new StringBuilder();
		for (Map.Entry<MOperation, Set<String>> e : impls.entrySet()) {
			boolean wrap = nd && !nondet.contains(e.getKey());
			StringBuilder set = new StringBuilder();
			for (String n : e.getValue()) set.append(set.length() == 0 ? "" : ", ").append(q(n));
			disp.append(disp.length() == 0 ? "" : " [] ").append("s.cls[self] \\in {").append(set).append("} -> [op |-> ").append(q(qn(e.getKey())))
					.append(", r |-> ").append(wrap ? "{" : "").append("Run_").append(done.get(e.getKey())).append("(s, self").append(args).append(wrap ? ")}]" : ")]");
		}
		String call = "\\* step " + s.toString().substring(5) + ": the call on self in state s, the operation its class resolves\nCall_" + tag
				+ "(s, self" + args + ") == CASE " + disp + "\n";
		String rec = ", self |-> self, args |-> <<" + String.join(", ", argNames(ps)) + ">>";
		String out = outRecord(impls.keySet());
		String a = null, quant, rec1; // rec1: the step on one given record self, for the fairness of a call class
		if (s.kind.equals("call") && nd) // PlusCal's either and with: the step is enabled for each result r that is no Fail
			a = call + "Step_" + tag + "(self" + args + ") ==\n  LET x == Call_" + tag + "(st, self" + args + ") IN\n  \\E r \\in x.r :\n    /\\ r # Fail\n    /\\ st' = r.s\n"
					+ "    /\\ last' = [step |-> \"call\", op |-> x.op" + rec + ", pre |-> st" + out.replace("x.r", "r") + "]\n\n";
		if (s.kind.equals("call")) {
			if (!nd) a = call + "Step_" + tag + "(self" + args + ") ==\n  LET x == Call_" + tag + "(st, self" + args + ") IN\n  /\\ x.r # Fail\n  /\\ st' = x.r.s\n"
					+ "  /\\ last' = [step |-> \"call\", op |-> x.op" + rec + ", pre |-> st" + out + "]\n\n";
			StringBuilder qf = new StringBuilder("\\E self \\in {o \\in st.objs : st.cls[o] \\in " + Translator.classSet(c) + "}");
			for (int i = 0; i < ps.size(); i++) qf.append(", ").append(argNames(ps).get(i)).append(" \\in ").append(doms.get(i));
			quant = qf + " : Step_" + tag + "(self" + args + ")";
			rec1 = "(self \\in {o \\in st.objs : st.cls[o] \\in " + Translator.classSet(c) + "} /\\ " + exists(ps, doms) + "Step_" + tag + "(self" + args + "))";
			if (process(c) != null && ps.isEmpty()) { // a step of a process: self ranges over the process set, as in PlusCal's Next
				quant = "\\E self \\in ProcSet_" + c.name() + " : Step_" + tag + "(self)";
				rec1 = "Step_" + tag + "(self)";
			}
		} else {
			a = call + "Step_" + tag + "(p" + args + ") ==\n  LET s1 == New_" + c.name() + "(st, p) IN\n  LET x == Call_" + tag + "(s1, p" + args
					+ ") IN\n  /\\ x.r # Fail\n  /\\ st' = x.r.s\n  /\\ last' = [step |-> \"new+call\", op |-> x.op"
					+ rec.replace("self |-> self", "self |-> p") + ", pre |-> " + (mutant("atpre-new") ? "st" : "s1") + out + "]\n\n"; // atpre-new: @pre before new
			StringBuilder qf = new StringBuilder("\\E p \\in Pool_" + c.name() + " \\ st.objs : LET s1 == New_" + c.name() + "(st, p) IN \\E ");
			if (ps.isEmpty()) quant = "\\E p \\in Pool_" + c.name() + " \\ st.objs : Step_" + tag + "(p)";
			else {
				for (int i = 0; i < ps.size(); i++) qf.append(i == 0 ? "" : ", ").append(argNames(ps).get(i)).append(" \\in ").append(doms.get(i));
				quant = qf + " : Step_" + tag + "(p" + args + ")";
			}
			rec1 = "(self \\in Pool_" + c.name() + " \\ st.objs /\\ " + (ps.isEmpty() ? "" : "LET s1 == New_" + c.name() + "(st, self) IN ") + exists(ps, doms)
					+ "Step_" + tag + "(self" + args + "))";
		}
		return new String[] { a, quant, rec1 };
	}

	/** "\\E a_p \\in dom, ... : " over the parameters ps, or "" when there are none. */
	private static String exists(List<String> ps, List<String> doms) {
		if (ps.isEmpty()) return "";
		List<String> b = new ArrayList<>();
		for (int i = 0; i < ps.size(); i++) b.add(argNames(ps).get(i) + " \\in " + doms.get(i));
		return "\\E " + String.join(", ", b) + " : ";
	}

	private static List<String> argNames(List<String> ps) {
		List<String> l = new ArrayList<>();
		for (String p : ps) l.add("a_" + p);
		return l;
	}

	private List<MClass> concrete(MClass c) {
		List<MClass> l = new ArrayList<>();
		for (MClass k : pools.keySet()) if (k == c || k.isSubClassifierOf(c)) l.add(k);
		return l;
	}

	/** The values the environment passes for parameter i of op, in state s (settings: param, domain). */
	private String domain(MOperation op, int i, String s) {
		VarDecl d = op.paramList().varDecl(i);
		Type t = d.type();
		List<String> vals = set.params.get(op.cls().name() + "::" + op.name() + "." + d.name());
		String tn = t.isTypeOfClass() ? ((MClass) t).name() : t.toString();
		if (vals == null) vals = set.domains.get(tn);
		if (vals == null) {
			if (t.isTypeOfBoolean()) vals = List.of("true", "false");
			else if (t.isTypeOfEnum()) {
				vals = new ArrayList<>();
				for (String l : ((EnumType) t).getLiterals()) vals.add("#" + l);
			} else throw new Translator.Refusal("no domain for a parameter of type " + tn, qn(op) + "(" + d.name() + ")");
		}
		return values(t, vals, s);
	}

	/** A TLA+ set of the values listed for type t. */
	private String values(Type t, List<String> vals, String s) {
		Translator.K k = Translator.kind(t);
		List<String> parts = new ArrayList<>();
		List<String> single = new ArrayList<>();
		for (String v : vals) {
			if (v.equals("undefined")) single.add("Undef");
			else if (k == Translator.K.OBJ && v.equals("objects"))
				parts.add("{o \\in " + s + ".objs : " + s + ".cls[o] \\in " + Translator.classSet((MClass) t) + "}");
			else if (k == Translator.K.INT && v.matches("-?\\d+\\.\\.-?\\d+")) {
				String[] ab = v.split("\\.\\.");
				parts.add("(" + ab[0] + ")..(" + ab[1] + ")");
			} else if (k == Translator.K.INT && v.matches("-?\\d+")) single.add("(" + v + ")");
			else if (k == Translator.K.STR && v.startsWith("'")) single.add(q(v.substring(1, v.length() - 1)));
			else if (k == Translator.K.BOOL && (v.equals("true") || v.equals("false"))) single.add(v.toUpperCase());
			else if (k == Translator.K.ENUM && v.startsWith("#") && ((EnumType) t).getLiterals().contains(v.substring(1)))
				single.add(q(((EnumType) t).name() + "::" + v.substring(1)));
			else throw new Translator.Refusal("settings: value " + v + " for type " + t, "");
		}
		if (!single.isEmpty() || parts.isEmpty()) parts.add("{" + String.join(", ", single) + "}");
		return String.join(" \\cup ", parts);
	}

	private String bound() {
		List<String> c = new ArrayList<>();
		for (Map.Entry<String, MAttribute> e : attrs.entrySet()) {
			Type t = e.getValue().type();
			List<String> b = set.bounds.get(t.toString());
			if (b == null || !(t.isTypeOfInteger() || t.isTypeOfString())) continue;
			c.add("(\\A o \\in st.objs \\cap DOMAIN st.att[" + q(e.getKey()) + "] : st.att[" + q(e.getKey()) + "][o] \\in " + values(t, b, "st")
					+ " \\cup {Undef})");
		}
		return c.isEmpty() ? null : String.join("\n  /\\ ", c);
	}

	// ---------------------------------------------------------------- operations

	/** The variables a body reads or writes: self, the parameters, result, the declared and assigned ones. */
	private static Set<String> variables(MOperation op) {
		Set<String> v = new LinkedHashSet<>();
		v.add("self");
		v.addAll(op.paramNames());
		if (op.hasResultType()) v.add("result");
		collect(op.getStatement(), v, null);
		return v;
	}

	/** Adds the variables statement s declares or assigns to vars, and the ones it assigns to assigned. */
	private static void collect(MStatement s, Set<String> vars, Set<String> assigned) {
		if (s instanceof MSequenceStatement) for (MStatement x : ((MSequenceStatement) s).getStatements()) collect(x, vars, assigned);
		else if (s instanceof MLabelledStatement l) collect(l.getStatement(), vars, assigned);
		else if (s instanceof MBlockStatement) {
			for (VarDecl d : ((MBlockStatement) s).getVariableDeclarations()) {
				vars.add(d.name());
				if (assigned != null) assigned.add(d.name());
			}
			collect(((MBlockStatement) s).getBody(), vars, assigned);
		} else if (s instanceof MVariableAssignmentStatement) {
			vars.add(((MVariableAssignmentStatement) s).getVariableName());
			if (assigned != null) assigned.add(((MVariableAssignmentStatement) s).getVariableName());
		} else if (s instanceof MConditionalExecutionStatement) {
			collect(((MConditionalExecutionStatement) s).getThenStatement(), vars, assigned);
			collect(((MConditionalExecutionStatement) s).getElseStatement(), vars, assigned);
		} else if (s instanceof MEitherStatement e) for (MStatement x : e.getBranches()) collect(x, vars, assigned);
		else if (s instanceof MWithStatement w) {
			vars.add(withVar(w));
			collect(w.getBody(), vars, assigned);
		}
	}

	/** Translates op (Pre_, Body_, Run_ definitions) once; throws its refusal. */
	private void operation(MOperation op) {
		if (done.containsKey(op)) return;
		if (refused.containsKey(op)) throw refused.get(op);
		String n = id(op.cls().name() + "_" + op.name());
		Translator.Unit u = tr.begin();
		active.push(op);
		try {
			if (!op.hasStatement())
				throw new Translator.Refusal(op.hasExpression() ? "call of a query operation as a step" : "operation without body (pre/post only)", qn(op));
			if (!(op.cls() instanceof MClass)) throw new Translator.Refusal("operation of a non-class", qn(op));
			MClass oc = (MClass) op.cls();
			if (!oc.getAllOwnedProtocolStateMachines().isEmpty()) throw new Translator.Refusal("class with a protocol state machine", oc.name());
			for (MClass k : concrete(oc))
				if (!k.getAllOwnedProtocolStateMachines().isEmpty()) throw new Translator.Refusal("class with a protocol state machine", k.name());
			for (VarDecl d : op.paramList()) Translator.kind(d.type());
			Set<String> vars = variables(op);
			List<String> params = new ArrayList<>();
			params.add("s");
			params.add("self");
			for (String p : op.paramNames()) params.add("a_" + p);
			String sig = "(" + String.join(", ", params) + ")";
			StringBuilder b = new StringBuilder("\\* " + qn(op) + "\n");
			// Preconditions: USE refuses the call unless each is true (MSystem.evaluatePreConditions).
			b.append(pres(op, n, sig));
			// The body, from the configuration at entry.
			StringBuilder c0 = new StringBuilder("[s |-> s");
			for (String v : vars) {
				String init = v.equals("self") ? "self" : op.paramNames().contains(v) ? "a_" + v : v.equals("result") ? "Unset" : "Undef";
				c0.append(", v_").append(v).append(" |-> ").append(init);
			}
			c0.append("]");
			boolean nd = choice(op.getStatement());
			if (nd && !(op.cls() instanceof MClass k && process(k) != null))
				throw new Translator.Refusal("either or with outside a process step", qn(op) + ": USE runs them only in a process step, which names its choice");
			if (nd && op.hasResultType()) throw new Translator.Refusal("either or with in an operation with a result", qn(op));
			String body = nd ? sstmt(op.getStatement(), "c0", vars, "  ") : stmt(op.getStatement(), "c0", vars, "  ");
			b.append("Body_").append(n).append(sig).append(" ==\n  LET c0 == ").append(c0).append(" IN\n").append(body).append("\n");
			// A declared result must be assigned (MSystem.assertResultValueValid).
			String fin = op.hasResultType() && !mutant("result") ? "IF r = Fail THEN Fail ELSE IF r.v_result = Unset THEN Fail ELSE r" : "r"; // result: an unset result is no failure
			if (nd) { // the set of the configurations the step can end in, Fail among them
				b.append("Run_").append(n).append(sig).append(" == IF Pre_").append(n).append(sig).append(" THEN Body_").append(n).append(sig)
						.append(" ELSE {Fail}\n\n");
				nondet.add(op);
			} else
			b.append("Run_").append(n).append(sig).append(" == IF Pre_").append(n).append(sig).append(" THEN (LET r == Body_")
					.append(n).append(sig).append(" IN ").append(fin).append(") ELSE Fail\n\n");
			posts(op);
			defs.append(b);
			done.put(op, n);
		} catch (Translator.Refusal r) {
			refused.put(op, r);
			throw r;
		} finally {
			active.pop();
			tr.end();
		}
	}

	/** Pre_n: USE refuses the call unless each precondition is true (MSystem.evaluatePreConditions);
	 * PreC_n_name: one precondition, for the verdicts a trace compares. */
	private String pres(MOperation op, String n, String sig) {
		Map<String, String> penv = new HashMap<>();
		penv.put("self", "self");
		for (String p : op.paramNames()) penv.put(p, "a_" + p);
		StringBuilder b = new StringBuilder();
		List<String> pres = new ArrayList<>();
		for (MPrePostCondition pc : op.preConditions()) {
			String pn = "PreC_" + n + "_" + id(pc.name());
			b.append(pn).append(sig).append(" == (").append(expr(pc.expression(), "s", null, penv)).append(") = TRUE\n");
			pres.add(pn + sig);
			preNames.put(pn, qn(op) + "::" + pc.name());
		}
		if (!pres.isEmpty() && mutant("guard")) pres.clear(); // guard: the preconditions are ignored
		b.append("Pre_").append(n).append(sig).append(" ==").append(pres.isEmpty() ? " TRUE\n" : "\n  /\\ " + String.join("\n  /\\ ", pres) + "\n");
		return b.toString();
	}

	/** PreC_ operator -> the precondition it checks, C::op::name. */
	final Map<String, String> preNames = new LinkedHashMap<>();

	/**
	 * The contract of op, for a trace that enters and exits it (openter, opexit): Pre_ and the
	 * postconditions, read on a step whose last.op is op. No step of Next runs a contract: the
	 * states after the call are those the postconditions allow, which TLC cannot enumerate.
	 */
	private void contract(MOperation op) {
		if (done.containsKey(op)) { // a step translated it: Pre_ and the posts exist
			contracts.put(op, done.get(op));
			return;
		}
		String n = id(op.cls().name() + "_" + op.name());
		Translator.Unit u = tr.begin();
		try {
			if (!(op.cls() instanceof MClass)) throw new Translator.Refusal("operation of a non-class", qn(op));
			for (VarDecl d : op.paramList()) Translator.kind(d.type());
			if (op.hasResultType()) Translator.kind(op.resultType());
			List<String> params = new ArrayList<>(List.of("s", "self"));
			for (String p : op.paramNames()) params.add("a_" + p);
			String text = "\\* contract " + qn(op) + "\n" + pres(op, n, "(" + String.join(", ", params) + ")") + "\n";
			posts(op);
			defs.append(text);
			contracts.put(op, n);
		} finally {
			tr.end();
		}
	}

	private final Map<MOperation, String> contracts = new LinkedHashMap<>();

	/** The variables the posts of the operations read in their final value: result and assigned parameters. */
	private String outRecord(Set<MOperation> impls) {
		Set<String> out = new TreeSet<>();
		for (MOperation op : impls) out.addAll(outVars(op));
		if (out.isEmpty()) return "";
		List<String> f = new ArrayList<>();
		for (String v : out) f.add("v_" + v + " |-> IF \"v_" + v + "\" \\in DOMAIN x.r THEN x.r.v_" + v + " ELSE Undef");
		return ", out |-> [" + String.join(", ", f) + "]";
	}

	private static Set<String> outVars(MOperation op) {
		Set<String> assigned = new TreeSet<>();
		if (op.hasStatement()) collect(op.getStatement(), new LinkedHashSet<>(), assigned);
		Set<String> out = new TreeSet<>();
		if (op.hasResultType()) out.add("result");
		for (String p : op.paramNames()) if (assigned.contains(p)) out.add(p);
		return out;
	}

	private final Map<MOperation, String> postText = new HashMap<>();
	private final Map<MOperation, List<String[]>> postChecks = new HashMap<>();

	/**
	 * Postconditions: on a step that ran op, each holds in (last.pre, st) (MSystem.evaluatePostConditions).
	 * USE rolls back a call whose postcondition fails, so a postcondition that does not translate
	 * leaves the step's successors unknown: the operation is refused. A postcondition the settings
	 * skip is not checked, and its step is kept.
	 */
	private void posts(MOperation op) {
		StringBuilder inv = new StringBuilder();
		List<String[]> rows = new ArrayList<>();
		Set<String> out = outVars(op);
		Map<String, String> env = new HashMap<>();
		env.put("self", "last.self");
		List<String> ps = op.paramNames();
		for (int i = 0; i < ps.size(); i++) env.put(ps.get(i), out.contains(ps.get(i)) ? "last.out.v_" + ps.get(i) : "last.args[" + (i + 1) + "]");
		if (op.hasResultType()) env.put("result", "last.out.v_result");
		for (MPrePostCondition pc : op.postConditions()) {
			String key = qn(op) + "::" + pc.name();
			if (set.skip.contains(key)) {
				rows.add(new String[] { null, key });
				continue;
			}
			String n = "Post_" + id(op.cls().name() + "_" + op.name() + "_" + pc.name());
			try {
				String e = expr(pc.expression(), "st", mutant("atpre") ? "st" : "last.pre", env); // atpre: @pre reads the state after the call
				inv.append("\\* post ").append(key).append('\n').append(n).append(" == last.op = ").append(q(qn(op))).append(" => (")
						.append(e).append(") = TRUE\n\n");
				rows.add(new String[] { n, key });
			} catch (Translator.Refusal r) {
				throw new Translator.Refusal("postcondition: " + r.construct, key + ": " + r.getMessage());
			}
		}
		postText.put(op, inv.toString());
		postChecks.put(op, rows);
	}

	// ---------------------------------------------------------------- statements

	/**
	 * The configuration after statement s from configuration c, or Fail. A statement fails, and USE
	 * rolls the whole call back, where its evaluation throws (EvalUtil, MSystem): an undefined
	 * object to assign to or to link, a link that already exists or does not exist.
	 */
	private String stmt(MStatement s, String c, Set<String> vars, String ind) {
		Map<String, String> env = envOf(c, vars);
		String state = c + ".s";
		String read = !c.equals("c0") && reads(s) && mutant("stale-read") ? "c0.s" : state; // stale-read: a statement reads the state at entry
		if (s instanceof MEmptyStatement) return ind + c;
		if (s instanceof MLabelledStatement l) return stmt(l.getStatement(), c, vars, ind); // the atomic spec ignores every label
		if (s instanceof MSequenceStatement) {
			List<MStatement> l = ((MSequenceStatement) s).getStatements();
			if (l.isEmpty()) return ind + c;
			StringBuilder b = new StringBuilder();
			String prev = c;
			for (int i = 0; i < l.size(); i++) {
				if (i == l.size() - 1) {
					b.append(stmt(l.get(i), prev, vars, ind));
					break;
				}
				String nx = fresh("c");
				b.append(ind).append("LET ").append(nx).append(" ==\n").append(stmt(l.get(i), prev, vars, ind + "    ")).append("\n")
						.append(ind).append("IN IF ").append(nx).append(" = Fail THEN ").append(mutant("nofail") ? prev : "Fail").append(" ELSE\n"); // nofail: a failed statement is skipped
				prev = nx;
			}
			return b.toString();
		}
		if (s instanceof MBlockStatement) {
			MBlockStatement bl = (MBlockStatement) s;
			if (bl.getVariableDeclarations().isEmpty()) return stmt(bl.getBody(), c, vars, ind);
			// declare assigns undefined to each variable (MBlockStatement.execute).
			List<String> ex = new ArrayList<>();
			for (VarDecl d : bl.getVariableDeclarations()) ex.add("!.v_" + d.name() + " = Undef");
			String nx = fresh("c");
			return ind + "LET " + nx + " == [" + c + " EXCEPT " + String.join(", ", ex) + "] IN\n" + stmt(bl.getBody(), nx, vars, ind);
		}
		if (s instanceof MVariableAssignmentStatement) {
			MVariableAssignmentStatement va = (MVariableAssignmentStatement) s;
			MRValue rv = va.getValue();
			if (rv instanceof MRValueNewObject) {
				MNewObjectStatement ns = ((MRValueNewObject) rv).getNewObjectStatement();
				String[] made = create(ns, state, ind);
				return made[0] + ind + "[" + c + " EXCEPT !.s = " + made[1] + ", !.v_" + va.getVariableName() + " = " + made[2] + "]";
			}
			return ind + "[" + c + " EXCEPT !.v_" + va.getVariableName() + " = " + rvalue(rv, read, env) + "]";
		}
		if (s instanceof MNewObjectStatement) {
			String[] made = create((MNewObjectStatement) s, state, ind);
			return made[0] + ind + "[" + c + " EXCEPT !.s = " + made[1] + "]";
		}
		if (s instanceof MAttributeAssignmentStatement) {
			MAttributeAssignmentStatement aa = (MAttributeAssignmentStatement) s;
			MAttribute a = aa.getAttribute();
			String key = ((MClass) a.owner()).name() + "::" + a.name();
			if (a.isDerived()) throw new Translator.Refusal("assignment to a derived attribute", key);
			if (!attrs.containsKey(key)) throw new Translator.Refusal("assignment to an attribute the state does not hold", key);
			String o = fresh("o");
			String target = expr(aa.getObject(), read, null, env);
			String v = rvalue(aa.getRValue(), read, env);
			String head = ind + "LET " + o + " == " + target + " IN IF " + o + " = Undef THEN ";
			if (mutant("frame-att")) // frame-att: the other objects lose their value of the attribute
				return head + "Fail ELSE [" + c + " EXCEPT !.s.att[" + q(key) + "] = [x \\in DOMAIN @ |-> IF x = " + o + " THEN " + v + " ELSE Undef]]";
			return head + (mutant("undef-target") ? c : "Fail") + " ELSE [" + c // undef-target: an undefined object is no failure
					+ " EXCEPT !.s.att[" + q(key) + "][" + o + "] = " + v + "]";
		}
		if (s instanceof MConditionalExecutionStatement) {
			// An undefined condition runs the else branch (MConditionalExecutionStatement.execute).
			MConditionalExecutionStatement ce = (MConditionalExecutionStatement) s;
			String b = fresh("b");
			return ind + "LET " + b + " == " + expr(ce.getCondition(), read, null, env) + " IN\n" + ind + "IF " + b
					+ (mutant("ifundef") ? " # FALSE THEN\n" : " = TRUE THEN\n") // ifundef: an undefined condition runs the then branch
					+ stmt(ce.getThenStatement(), c, vars, ind + "  ") + "\n" + ind + "ELSE\n" + stmt(ce.getElseStatement(), c, vars, ind + "  ");
		}
		if (s instanceof MLinkInsertionStatement || s instanceof MLinkDeletionStatement) {
			boolean ins = s instanceof MLinkInsertionStatement;
			MAssociation as = ins ? ((MLinkInsertionStatement) s).getAssociation() : ((MLinkDeletionStatement) s).getAssociation();
			List<MRValue> parts = ins ? ((MLinkInsertionStatement) s).getParticipants() : ((MLinkDeletionStatement) s).getParticipants();
			if (!assocs.containsKey(as.name()))
				throw new Translator.Refusal((ins ? "insert into " : "delete from ") + "a non-plain association", as.name() + ": " + plainAssociation(as));
			List<String> ps = new ArrayList<>();
			StringBuilder lets = new StringBuilder();
			StringBuilder undef = new StringBuilder();
			for (MRValue rv : parts) {
				String p = fresh("p");
				ps.add(p);
				lets.append(lets.length() == 0 ? "" : " ").append(p).append(" == ").append(rvalue(rv, read, env));
				undef.append(undef.length() == 0 ? "" : " \\/ ").append(p).append(" = Undef");
			}
			String t = "<<" + String.join(", ", ps) + ">>";
			String links = state + ".lnk[" + q(as.name()) + "]";
			String dup = mutant("dup-link") ? c : "Fail"; // dup-link: a link already there, or missing, is no failure
			String upd = ins && mutant("frame-link") ? "{" + t + "}" : "@ " + (ins ? "\\cup" : "\\") + " {" + t + "}"; // frame-link: the other links are lost
			return ind + "LET " + lets + " IN IF " + undef + " THEN Fail ELSE IF " + t + (ins ? " \\in " : " \\notin ") + links + " THEN " + dup + " ELSE ["
					+ c + " EXCEPT !.s.lnk[" + q(as.name()) + "] = " + upd + "]";
		}
		if (s instanceof MIterationStatement) {
			Translator.K k = Translator.kind(((MIterationStatement) s).getRange().type());
			throw new Translator.Refusal(k == Translator.K.SET || k == Translator.K.BAG ? "for over an unordered collection (USE iterates in hash order)"
					: "for over a sequence", s.toString());
		}
		if (s instanceof MWhileStatement) throw new Translator.Refusal("while loop (unbounded)", s.toString());
		if (s instanceof MObjectOperationCallStatement cs) return inlineCall(cs, c, read, env, ind);
		if (s instanceof MAssertStatement as) {
			// A true condition changes nothing. A false or undefined one stops TLC with an Assert error
			// (USE stops the run: MAssertStatement.execute). Fail after the Assert is never reached.
			String text = "Assertion `" + as.getCondition() + "' is false or undefined.";
			if (as.getMessage() != null) {
				if (!(as.getMessage() instanceof org.tzi.use.uml.ocl.expr.ExpConstString))
					throw new Translator.Refusal("assert with a message that is not a string literal", s.toString());
				text += " " + ((org.tzi.use.uml.ocl.expr.ExpConstString) as.getMessage()).value();
			}
			String b = fresh("b");
			return ind + "LET " + b + " == " + expr(as.getCondition(), read, null, env) + " IN\n" + ind + "IF " + b + " = TRUE THEN " + c
					+ " ELSE IF Assert(FALSE, " + q(text) + ") THEN Fail ELSE Fail";
		}
		if (s instanceof MAwaitStatement aw && (atomic || inChoice > 0)) // in a branch of either or a with body, USE fails the step on a false await; the atomic reading: a false await disables Run, as USE's atomicRun
			return ind + "IF " + expr(aw.getCondition(), read, null, env) + " = TRUE THEN " + c + " ELSE Fail";
		if (s instanceof MAwaitStatement) throw new Translator.Refusal("await outside the top level of a split body", s.toString());
		if (s instanceof MObjectDestructionStatement) throw new Translator.Refusal("destroy in a body", s.toString());
		if (s instanceof MNewLinkObjectStatement) throw new Translator.Refusal("new link object in a body", s.toString());
		if (s instanceof MLibraryOperationCallStatement) throw new Translator.Refusal("library operation call (ReadLine, WriteLine...)", s.toString());
		throw new Translator.Refusal("statement " + s.getClass().getSimpleName(), s.toString());
	}

	/** The operations whose body holds either or with: Run_ gives the set of the configurations they can end in. */
	private final Set<MOperation> nondet = new HashSet<>();

	/** The depth of either branches and with bodies being translated. */
	private int inChoice = 0;

	/** Whether s holds USE's either or with (PlusCal's either and with). */
	private static boolean choice(MStatement s) {
		if (s instanceof MEitherStatement || s instanceof MWithStatement) return true;
		for (MStatement x : parts(s)) if (choice(x)) return true;
		return false;
	}

	private static List<MStatement> parts(MStatement s) {
		List<MStatement> l = new ArrayList<>();
		if (s instanceof MSequenceStatement q) l.addAll(q.getStatements());
		else if (s instanceof MLabelledStatement x) l.add(x.getStatement());
		else if (s instanceof MBlockStatement b) l.add(b.getBody());
		else if (s instanceof MConditionalExecutionStatement ce) {
			l.add(ce.getThenStatement());
			if (ce.getElseStatement() != null) l.add(ce.getElseStatement());
		} else if (s instanceof MWhileStatement w) l.add(w.getBody());
		else if (s instanceof MIterationStatement f) l.add(f.getBody());
		else if (s instanceof MEitherStatement e) l.addAll(e.getBranches());
		else if (s instanceof MWithStatement w) l.add(w.getBody());
		return l;
	}

	/** A private field of the fork's MWithStatement, which has no getter for its variable and range. */
	private static Object withField(MWithStatement w, String name) {
		try {
			java.lang.reflect.Field f = MWithStatement.class.getDeclaredField(name);
			f.setAccessible(true);
			return f.get(w);
		} catch (ReflectiveOperationException x) {
			throw new Translator.Refusal("with statement of an unknown USE version", x.toString());
		}
	}

	private static String withVar(MWithStatement w) {
		return (String) withField(w, "fVarName");
	}

	/**
	 * The set of the configurations statement s can end in from configuration c, Fail among them,
	 * for a step whose body holds either or with. either S1 | S2 end is the union of its branches,
	 * one disjunct each; with v in S do T end is the union of T over v \in S, PlusCal's \E v \in S.
	 * A false await in a branch, and an undefined or empty range, give Fail: USE fails and undoes
	 * the step, so that choice has no successor, as in PlusCal.
	 */
	private String sstmt(MStatement s, String c, Set<String> vars, String ind) {
		if (!choice(s)) return ind + "{(\n" + stmt(s, c, vars, ind + "  ") + ")}";
		if (s instanceof MLabelledStatement l) return sstmt(l.getStatement(), c, vars, ind);
		if (s instanceof MSequenceStatement q) return sseq(q.getStatements(), 0, c, vars, ind);
		if (s instanceof MBlockStatement bl) {
			if (bl.getVariableDeclarations().isEmpty()) return sstmt(bl.getBody(), c, vars, ind);
			List<String> ex = new ArrayList<>();
			for (VarDecl d : bl.getVariableDeclarations()) ex.add("!.v_" + d.name() + " = Undef");
			String nx = fresh("c");
			return ind + "LET " + nx + " == [" + c + " EXCEPT " + String.join(", ", ex) + "] IN\n" + sstmt(bl.getBody(), nx, vars, ind);
		}
		if (s instanceof MConditionalExecutionStatement ce) {
			String b = fresh("b");
			return ind + "LET " + b + " == " + expr(ce.getCondition(), c + ".s", null, envOf(c, vars)) + " IN\n" + ind + "IF " + b + " = TRUE THEN\n"
					+ sstmt(ce.getThenStatement(), c, vars, ind + "  ") + "\n" + ind + "ELSE\n" + sstmt(ce.getElseStatement(), c, vars, ind + "  ");
		}
		inChoice++;
		try {
			if (s instanceof MEitherStatement e) {
				StringBuilder b = new StringBuilder();
				for (MStatement x : e.getBranches())
					b.append(b.length() == 0 ? ind + "(\n" : "\n" + ind + ") \\cup (\n").append(sstmt(x, c, vars, ind + "  "));
				return b.append("\n").append(ind).append(")").toString();
			}
			if (s instanceof MWithStatement w) {
				String r = fresh("r"), e = fresh("e"), cv = fresh("c");
				String range = expr((org.tzi.use.uml.ocl.expr.Expression) withField(w, "fSet"), c + ".s", null, envOf(c, vars));
				return ind + "LET " + r + " == " + range + " IN\n" + ind + "IF " + r + " = Undef THEN {Fail} ELSE IF " + r + " = {} THEN {Fail} ELSE\n"
						+ ind + "UNION {(LET " + cv + " == [" + c + " EXCEPT !.v_" + withVar(w) + " = " + e + "] IN\n" + sstmt(w.getBody(), cv, vars, ind + "  ")
						+ ") :\n" + ind + "  " + e + " \\in " + r + "}";
			}
		} finally {
			inChoice--;
		}
		throw new Translator.Refusal("either or with inside " + s.getClass().getSimpleName(), s.toString());
	}

	/** The statements l from i on, from configuration c, as a set of configurations. */
	private String sseq(List<MStatement> l, int i, String c, Set<String> vars, String ind) {
		if (l.isEmpty()) return ind + "{" + c + "}";
		if (i == l.size() - 1) return sstmt(l.get(i), c, vars, ind);
		String nx = fresh("c");
		if (!choice(l.get(i)))
			return ind + "LET " + nx + " ==\n" + stmt(l.get(i), c, vars, ind + "    ") + "\n" + ind + "IN IF " + nx + " = Fail THEN {Fail} ELSE\n"
					+ sseq(l, i + 1, nx, vars, ind);
		return ind + "UNION {(IF " + nx + " = Fail THEN {Fail} ELSE\n" + sseq(l, i + 1, nx, vars, ind + "  ") + ") :\n" + ind + "  " + nx + " \\in\n"
				+ sstmt(l.get(i), c, vars, ind + "    ") + "}";
	}

	/** The operations being translated, innermost first: a call back into one is a recursion. */
	private final java.util.ArrayDeque<MOperation> active = new java.util.ArrayDeque<>();

	/** Whether statement s holds a label anywhere (a PlusCal procedure, not a macro). */
	private static boolean labelled(MStatement s) {
		if (s instanceof MLabelledStatement) return true;
		if (s instanceof MSequenceStatement) {
			for (MStatement x : ((MSequenceStatement) s).getStatements()) if (labelled(x)) return true;
			return false;
		}
		if (s instanceof MBlockStatement) return labelled(((MBlockStatement) s).getBody());
		if (s instanceof MConditionalExecutionStatement)
			return labelled(((MConditionalExecutionStatement) s).getThenStatement()) || labelled(((MConditionalExecutionStatement) s).getElseStatement());
		if (s instanceof MWhileStatement) return labelled(((MWhileStatement) s).getBody());
		if (s instanceof MIterationStatement) return labelled(((MIterationStatement) s).getBody());
		return false;
	}

	/**
	 * A call statement to an unlabelled operation, as a PlusCal macro: the callee's statements run
	 * on a fresh frame (self, parameters, locals) inside the caller's step, on the caller's state.
	 * The callee's preconditions hold or the call fails, as USE rolls the call back. Refused: a
	 * callee with a label, a result, a postcondition, an override or a recursion.
	 */
	private String inlineCall(MObjectOperationCallStatement cs, String c, String read, Map<String, String> env, String ind) {
		MOperation callee = cs.getOperation();
		String what = qn(callee);
		if (!callee.hasStatement()) throw new Translator.Refusal("call of an operation without a SOIL body in a body", what);
		if (!(callee.cls() instanceof MClass oc)) throw new Translator.Refusal("operation of a non-class", what);
		if (labelled(callee.getStatement())) throw new Translator.Refusal("call of an operation with labels (a PlusCal procedure) in a body", what);
		if (callee.hasResultType()) throw new Translator.Refusal("call statement of an operation with a result in a body", what);
		if (choice(callee.getStatement())) throw new Translator.Refusal("call of an operation with either or with in a body", what);
		if (!callee.postConditions().isEmpty()) throw new Translator.Refusal("call of an operation with a postcondition in a body", what);
		if (active.contains(callee)) throw new Translator.Refusal("recursive call in a body", what);
		for (MClass k : concrete(oc))
			if (k.operation(callee.name(), true) != callee) throw new Translator.Refusal("call of an operation a subclass overrides in a body", what + " in " + k.name());
		operation(callee);
		String n = done.get(callee);
		Set<String> vars = variables(callee);
		List<String> ps = callee.paramNames();
		String o = fresh("o");
		StringBuilder lets = new StringBuilder("LET " + o + " == " + expr(cs.getObject(), read, null, env) + " IN");
		List<String> args = new ArrayList<>();
		for (int i = 0; i < ps.size(); i++) {
			String a = fresh("a");
			lets.append(" LET ").append(a).append(" == ").append(expr(cs.getArguments()[i], read, null, env)).append(" IN");
			args.add(a);
		}
		StringBuilder frame = new StringBuilder("[s |-> " + c + ".s");
		for (String v : vars) {
			int i = ps.indexOf(v);
			frame.append(", v_").append(v).append(" |-> ").append(v.equals("self") ? o : i >= 0 ? args.get(i) : "Undef");
		}
		frame.append("]");
		String sig = "(" + c + ".s, " + o + String.join("", args.stream().map(a -> ", " + a).toList()) + ")";
		String ci = fresh("c"), r = fresh("c");
		return ind + lets + " IF " + o + " = Undef THEN Fail ELSE\n" + ind + "IF ~Pre_" + n + sig + " THEN Fail ELSE\n"
				+ ind + "LET " + ci + " == " + frame + " IN\n" + ind + "LET " + r + " ==\n" + stmt(callee.getStatement(), ci, vars, ind + "  ") + "\n"
				+ ind + "IN IF " + r + " = Fail THEN Fail ELSE [" + c + " EXCEPT !.s = " + r + ".s]";
	}

	/** Whether statement s reads the state through an expression of its own (stale-read changes those). */
	private static boolean reads(MStatement s) {
		return s instanceof MVariableAssignmentStatement || s instanceof MAttributeAssignmentStatement || s instanceof MConditionalExecutionStatement
				|| s instanceof MLinkInsertionStatement || s instanceof MLinkDeletionStatement;
	}

	private String rvalue(MRValue rv, String state, Map<String, String> env) {
		if (rv instanceof MRValueExpression) return expr(((MRValueExpression) rv).getExpression(), state, null, env);
		if (rv instanceof MRValueOperationCall) throw new Translator.Refusal("call of an operation with a SOIL body inside a body", rv.toString());
		if (rv instanceof MRValueNewObject) throw new Translator.Refusal("new inside an expression of a statement", rv.toString());
		throw new Translator.Refusal("rvalue " + rv.getClass().getSimpleName(), rv.toString());
	}

	/** LET prefix, new state, new object: a fresh object of the pool. CHOOSE picks a fixed one; under
	 * symmetry any other fresh one gives a state of the same class. No fresh object left: Fail. */
	private String[] create(MNewObjectStatement ns, String state, String ind) {
		MClass k = ns.getObjectClass();
		if (ns.getObjectName() != null) throw new Translator.Refusal("new with an object name", ns.toString());
		if (!pools.containsKey(k)) throw new Translator.Refusal("new of a class without pool", k.name());
		if (refusedNew.containsKey(k)) throw refusedNew.get(k);
		String f = fresh("f");
		String pre = ind + "IF Pool_" + k.name() + " \\ " + state + ".objs = {} THEN Fail ELSE\n" + ind + "LET " + f + " == CHOOSE x \\in Pool_"
				+ k.name() + (mutant("new-fresh") ? "" : " \\ " + state + ".objs") + " : TRUE IN\n"; // new-fresh: may take a live object
		return new String[] { pre, "New_" + k.name() + "(" + state + ", " + f + ")", f };
	}
}
