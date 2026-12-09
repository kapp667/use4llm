package org.tzi.use.plugin.tla;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.tzi.use.uml.mm.MAssociation;
import org.tzi.use.uml.mm.MAssociationClass;
import org.tzi.use.uml.mm.MAssociationEnd;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MClassInvariant;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MModelElementImpl;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.mm.MPrePostCondition;
import org.tzi.use.uml.ocl.type.EnumType;

/**
 * The environment of a USE model: how many objects of each class,
 * the values the environment passes as arguments, which steps it may take, and when the invariants
 * must hold. The translation depends only on the model and these settings.
 *
 * One directive per line, # starts a comment:
 *   objects C n                  a pool of n objects for class C (default 0: none)
 *   domain T v...                the arguments of type T: 'text', integers, a..b, true, false,
 *                                #literal, undefined; for a class, objects (the existing objects
 *                                of the class) and undefined. Default: Boolean and enumerations
 *                                all their values, other types none.
 *   param C::op p v...           the arguments of one parameter, instead of its type's domain
 *   step new C                   create an object of C, nothing else
 *   step call C::op              call op on an existing object of C or of a subclass
 *   step new C call op           create an object of C and call op on it, in one step
 *   calls C::o n [reuse]         a labelled operation o, run as n calls whose segments interleave
 *                                (Split rewrites it into a call class CoCall and its steps); with
 *                                reuse, a record whose call is done may start another call
 *   contract C::op               translate the preconditions and postconditions of op, with or
 *                                without a body, for a trace that enters and exits it (openter,
 *                                opexit); no step of Next runs it
 *   invariants every-state       invariants and multiplicities hold in every state (default)
 *   invariants after-calls       ... in the initial state and after every step but "new C"
 *   invariants after C::op...    ... in the initial state and after a call of one of these
 *   skip name                    do not check this invariant (C::inv), postcondition (C::op::post)
 *                                or multiplicity (Assoc::end)
 *   bound T v...                 do not explore states where an attribute of type T (Integer or
 *                                String) holds a defined value outside these
 *   symmetry                     TLC may treat the objects of a pool as interchangeable
 *   refines atomic               also write the atomic spec of the model (every label ignored,
 *                                each call one step) and a property Refines: the split spec
 *                                implements it
 *   init C::op                   the initial state is the state after "new C" and then C::op on
 *                                that object, on the empty state; op takes no parameter
 *   actionconstraint <TLA+>      TLC's ACTION_CONSTRAINT: a TLA+ expression over st and st', the rest
 *                                of the line as written (it may use # and quotes)
 *   view <TLA+>                  TLC's VIEW: a TLA+ expression over st and last, the rest of the line
 *   checkdeadlock                TLC reports a state with no successor (the default does not)
 *
 * The model can say each directive itself, as one key of a @tla(...) annotation on the element
 * the directive is about (annotations(), and the table in analysis/phase-e.md, unit E2). The file
 * is then optional. When both are given, merge() keeps what they agree on and refuses a conflict.
 */
final class Settings {

	static final class Step {
		final String kind; // new, call, new-call, calls
		final String cls;
		final String op;
		final int count; // calls only: the number of call records
		final boolean reuse; // calls only: a done record may start another call

		Step(String kind, String cls, String op) {
			this(kind, cls, op, 0, false);
		}

		Step(String kind, String cls, String op, int count, boolean reuse) {
			this.kind = kind;
			this.cls = cls;
			this.op = op;
			this.count = count;
			this.reuse = reuse;
		}

		@Override
		public String toString() {
			switch (kind) {
			case "new": return "step new " + cls;
			case "call": return "step call " + cls + "::" + op;
			case "calls": return "calls " + cls + "::" + op + " " + count + (reuse ? " reuse" : "");
			default: return "step new " + cls + " call " + op;
			}
		}
	}

	final Map<String, Integer> objects = new TreeMap<>();
	final Map<String, List<String>> domains = new TreeMap<>();
	final Map<String, List<String>> params = new TreeMap<>();
	final List<Step> steps = new ArrayList<>();
	final Set<String> contracts = new TreeSet<>();
	String invariants = "every-state";
	boolean invariantsGiven = false; // an invariants directive was read, not the default
	final Set<String> after = new TreeSet<>();
	final Set<String> skip = new TreeSet<>();
	final Map<String, List<String>> bounds = new TreeMap<>();
	boolean symmetry = false;
	boolean refines = false;
	String init = null; // C::op, or null for the empty initial state
	String actionConstraint = null; // a TLA+ expression, or null for none
	String view = null; // a TLA+ expression, or null for none
	boolean checkDeadlock = false;

	static Settings read(Path file) throws IOException {
		return parse(Files.readAllLines(file, StandardCharsets.UTF_8), file.toString());
	}

	static Settings parse(List<String> lines, String file) {
		Settings s = new Settings();
		int n = 0;
		for (String raw : lines) {
			n++;
			List<String> w = words(raw);
			if (w.isEmpty()) continue;
			try {
				if (s.raw(raw)) continue;
				s.directive(w);
			} catch (RuntimeException ex) {
				throw new IllegalArgumentException(file + ":" + n + ": " + ex.getMessage());
			}
		}
		return s;
	}

	/** Words of a line: 'quoted text' is one word, # outside quotes starts a comment unless a literal follows it. */
	static List<String> words(String line) {
		List<String> w = new ArrayList<>();
		int i = 0;
		while (i < line.length()) {
			char ch = line.charAt(i);
			if (Character.isWhitespace(ch)) {
				i++;
				continue;
			}
			if (ch == '#' && (i + 1 >= line.length() || !Character.isLetter(line.charAt(i + 1)))) break;
			int j = i;
			if (ch == '\'') {
				j = line.indexOf('\'', i + 1);
				if (j < 0) throw new IllegalArgumentException("unterminated string: " + line);
				j++;
			} else
				while (j < line.length() && !Character.isWhitespace(line.charAt(j))) j++;
			w.add(line.substring(i, j));
			i = j;
		}
		return w;
	}

	/** The directives whose value is TLA+ text: the rest of the line, not words. */
	private boolean raw(String line) {
		String t = line.strip();
		for (String d : new String[] { "actionconstraint", "view" }) {
			if (!t.equals(d) && !t.startsWith(d + " ") && !t.startsWith(d + "\t")) continue;
			String v = t.substring(d.length()).strip();
			if (v.isEmpty()) throw new IllegalArgumentException(d + " takes a TLA+ expression");
			if (d.equals("view")) view = v;
			else actionConstraint = v;
			return true;
		}
		return false;
	}

	private void directive(List<String> w) {
		String d = w.get(0);
		List<String> rest = w.subList(1, w.size());
		switch (d) {
		case "objects":
			need(w, 3, 3);
			objects.put(w.get(1), Integer.parseInt(w.get(2)));
			return;
		case "domain":
			need(w, 2, Integer.MAX_VALUE);
			domains.put(w.get(1), new ArrayList<>(rest.subList(1, rest.size())));
			return;
		case "param":
			need(w, 3, Integer.MAX_VALUE);
			params.put(w.get(1) + "." + w.get(2), new ArrayList<>(w.subList(3, w.size())));
			return;
		case "step":
			if (w.size() == 3 && w.get(1).equals("new")) steps.add(new Step("new", w.get(2), null));
			else if (w.size() == 3 && w.get(1).equals("call") && w.get(2).contains("::")) {
				String[] q = w.get(2).split("::");
				steps.add(new Step("call", q[0], q[1]));
			} else if (w.size() == 5 && w.get(1).equals("new") && w.get(3).equals("call"))
				steps.add(new Step("new-call", w.get(2), w.get(4)));
			else throw new IllegalArgumentException("step new C | step call C::op | step new C call op");
			return;
		case "calls":
			need(w, 3, 4);
			if (!w.get(1).contains("::") || w.size() == 4 && !w.get(3).equals("reuse")) throw new IllegalArgumentException("calls C::op n [reuse]");
			String[] c = w.get(1).split("::");
			steps.add(new Step("calls", c[0], c[1], Integer.parseInt(w.get(2)), w.size() == 4));
			return;
		case "contract":
			need(w, 2, 2);
			if (!w.get(1).contains("::")) throw new IllegalArgumentException("contract C::op");
			contracts.add(w.get(1));
			return;
		case "invariants":
			need(w, 2, Integer.MAX_VALUE);
			invariants = w.get(1);
			invariantsGiven = true;
			if (invariants.equals("after")) after.addAll(w.subList(2, w.size()));
			else if (!invariants.equals("every-state") && !invariants.equals("after-calls") || w.size() > 2)
				throw new IllegalArgumentException("invariants every-state | after-calls | after C::op...");
			return;
		case "skip":
			need(w, 2, Integer.MAX_VALUE);
			skip.addAll(rest);
			return;
		case "bound":
			need(w, 3, Integer.MAX_VALUE);
			bounds.put(w.get(1), new ArrayList<>(rest.subList(1, rest.size())));
			return;
		case "symmetry":
			need(w, 1, 1);
			symmetry = true;
			return;
		case "init":
			need(w, 2, 2);
			if (!w.get(1).contains("::")) throw new IllegalArgumentException("init C::op");
			init = w.get(1);
			return;
		case "checkdeadlock":
			need(w, 1, 1);
			checkDeadlock = true;
			return;
		case "refines":
			if (w.size() != 2 || !w.get(1).equals("atomic")) throw new IllegalArgumentException("refines atomic");
			refines = true;
			return;
		default:
			throw new IllegalArgumentException("unknown directive " + d);
		}
	}

	/** The keys of an operation's @tla that annotations() reads; Ops reads the others (fair, property, leadsTo). */
	static boolean environmentKey(String k) {
		return k.equals("step") || k.equals("calls") || k.equals("contract") || k.startsWith("param_");
	}

	/** The classes whose pool an annotation marks symmetric; merge() checks it is every pool or none. */
	private final Set<String> symmetric = new TreeSet<>();

	private void add(String where, String line) {
		try {
			if (!raw(line)) directive(words(line));
		} catch (RuntimeException ex) {
			throw new IllegalArgumentException(where + ": " + ex.getMessage());
		}
	}

	private static Map<String, String> tla(MModelElementImpl e) {
		return e.getAnnotation("tla") == null ? Map.of() : new TreeMap<>(e.getAnnotation("tla").getValues());
	}

	private static IllegalArgumentException unknown(String where, String k, String keys) {
		return new IllegalArgumentException(where + ": unknown key " + k + " in @tla, the keys here are " + keys);
	}

	private static void flag(String where, String k, String v) {
		if (!v.equals("true")) throw new IllegalArgumentException(where + ": @tla(" + k + "=\"" + v + "\") takes the value \"true\"");
	}

	/**
	 * The directives the model's @tla annotations give, each on the element it is about. Model:
	 * domain_T and bound_T for a type with no element of its own (Integer, String, Real, Boolean),
	 * invariants, refines, init. Class: objects, domain, step="new", symmetry="true". Enumeration: domain.
	 * Operation: step="call" or "new call", calls="n [reuse]", contract="true", param_p.
	 * Invariant, postcondition and association end: skip="true". Steps come in the order of the
	 * classes by name, the class's own step first, then its operations in declaration order.
	 */
	static Settings annotations(MModel model) {
		Settings s = new Settings();
		String mw = "model " + model.name();
		for (Map.Entry<String, String> kv : tla(model).entrySet()) {
			String k = kv.getKey(), v = kv.getValue();
			if (k.startsWith("domain_") || k.startsWith("bound_")) {
				String d = k.substring(0, k.indexOf('_')), t = k.substring(k.indexOf('_') + 1);
				if (model.getClass(t) != null || model.enumType(t) != null)
					throw new IllegalArgumentException(mw + ": @tla(" + k + ") names " + t + ", which has its own element: write @tla(domain=...) on " + t);
				s.add(mw, d + " " + t + " " + v);
			} else if (k.equals("invariants") || k.equals("refines") || k.equals("init")) s.add(mw, k + " " + v);
			else if (k.equals("actionConstraint") || k.equals("view")) {
				if (v.isBlank() || v.contains("\n")) throw new IllegalArgumentException(mw + ": @tla(" + k + ") takes one line of TLA+");
				s.add(mw, k.toLowerCase() + " " + v.replaceAll("\\\\([\"\\\\])", "$1")); // USE keeps the escapes \" and \\ of an annotation value
			} else if (k.equals("checkDeadlock")) {
				flag(mw, k, v);
				s.checkDeadlock = true;
			} else throw unknown(mw, k, "domain_T, bound_T, invariants, refines, init, actionConstraint, view and checkDeadlock");
		}
		List<EnumType> enums = new ArrayList<>(model.enumTypes());
		enums.sort((a, b) -> a.name().compareTo(b.name()));
		for (EnumType e : enums)
			for (Map.Entry<String, String> kv : tla(e).entrySet()) {
				if (!kv.getKey().equals("domain")) throw unknown("enumeration " + e.name(), kv.getKey(), "domain");
				s.add("enumeration " + e.name(), "domain " + e.name() + " " + kv.getValue());
			}
		for (MClass c : model.classes()) {
			String cw = "class " + c.name();
			for (Map.Entry<String, String> kv : tla((MModelElementImpl) c).entrySet()) {
				String k = kv.getKey(), v = kv.getValue();
				switch (k) {
				case "objects": case "domain": s.add(cw, k + " " + c.name() + " " + v); break;
				case "step":
					if (!v.equals("new")) throw new IllegalArgumentException(cw + ": a class takes @tla(step=\"new\"), write step=\"call\" or \"new call\" on the operation");
					s.add(cw, "step new " + c.name());
					break;
				case "symmetry": flag(cw, k, v); s.symmetric.add(c.name()); s.symmetry = true; break;
				default: throw unknown(cw, k, "objects, domain, step and symmetry");
				}
			}
			for (MAttribute a : c.attributes())
				if (!tla(a).isEmpty()) throw new IllegalArgumentException(cw + "::" + a.name() + ": an attribute takes no @tla key, a bound is per type: @tla(bound_T=...) on the model");
			List<MOperation> ops = new ArrayList<>(c.operations());
			ops.sort((a, b) -> Integer.compare(a.getPositionInModel(), b.getPositionInModel()));
			for (MOperation op : ops) {
				String q = c.name() + "::" + op.name(), ow = "operation " + q;
				for (Map.Entry<String, String> kv : tla(op).entrySet()) {
					String k = kv.getKey(), v = kv.getValue();
					if (k.startsWith("param_")) s.add(ow, "param " + q + " " + k.substring(6) + " " + v);
					else if (k.equals("calls")) s.add(ow, "calls " + q + " " + v);
					else if (k.equals("contract")) { flag(ow, k, v); s.add(ow, "contract " + q); }
					else if (k.equals("step") && v.equals("call")) s.add(ow, "step call " + q);
					else if (k.equals("step") && v.equals("new call")) s.add(ow, "step new " + c.name() + " call " + op.name());
					else if (k.equals("step")) throw new IllegalArgumentException(ow + ": @tla(step=\"" + v + "\") is \"call\" or \"new call\"");
				}
				for (MPrePostCondition pc : op.preConditions())
					if (!tla(pc).isEmpty()) throw new IllegalArgumentException(ow + "::" + pc.name() + ": a precondition takes no @tla key");
				for (MPrePostCondition pc : op.postConditions())
					for (Map.Entry<String, String> kv : tla(pc).entrySet()) {
						String pw = "postcondition " + q + "::" + pc.name();
						if (!kv.getKey().equals("skip")) throw unknown(pw, kv.getKey(), "skip");
						flag(pw, "skip", kv.getValue());
						s.add(pw, "skip " + q + "::" + pc.name());
					}
			}
		}
		for (MClassInvariant i : model.classInvariants())
			for (Map.Entry<String, String> kv : tla(i).entrySet()) {
				String iw = "invariant " + i.qualifiedName();
				if (kv.getKey().equals("at")) continue; // Ops reads it
				if (!kv.getKey().equals("skip")) throw unknown(iw, kv.getKey(), "skip and at");
				flag(iw, "skip", kv.getValue());
				s.add(iw, "skip " + i.qualifiedName());
			}
		for (MAssociation as : model.associations()) {
			if (!tla((MModelElementImpl) as).isEmpty()) throw new IllegalArgumentException("association " + as.name() + ": an association takes no @tla key, skip goes on an end");
			for (MAssociationEnd e : as.associationEnds())
				for (Map.Entry<String, String> kv : tla(e).entrySet()) {
					String ew = "association end " + as.name() + "::" + e.nameAsRolename();
					if (!kv.getKey().equals("skip")) throw unknown(ew, kv.getKey(), "skip");
					flag(ew, "skip", kv.getValue());
					s.add(ew, "skip " + as.name() + "::" + e.nameAsRolename());
				}
		}
		return s;
	}

	/**
	 * The settings of the file and of the model's annotations together. A directive both give must
	 * say the same, and any difference is refused, never settled in silence. The file's steps come
	 * first, then the model's steps the file does not have.
	 */
	static Settings merge(Settings file, Settings model) {
		Settings s = parse(file.text().lines().toList(), "settings");
		s.invariantsGiven = file.invariantsGiven;
		agree("objects", s.objects, model.objects);
		agree("domain", s.domains, model.domains);
		agree("param", s.params, model.params);
		agree("bound", s.bounds, model.bounds);
		for (Step st : model.steps) {
			if (s.steps.stream().anyMatch(x -> x.toString().equals(st.toString()))) continue;
			for (Step x : s.steps)
				if (x.kind.equals("calls") && st.kind.equals("calls") && x.cls.equals(st.cls) && x.op.equals(st.op))
					throw conflict(st.cls + "::" + st.op, x.toString(), st.toString());
			s.steps.add(st);
		}
		s.contracts.addAll(model.contracts);
		s.skip.addAll(model.skip);
		if (model.invariantsGiven) {
			String f = String.join(" ", s.invariants, String.join(" ", s.after)).trim(), m = String.join(" ", model.invariants, String.join(" ", model.after)).trim();
			if (s.invariantsGiven && !f.equals(m)) throw conflict("invariants", f, m);
			s.invariants = model.invariants;
			s.after.clear();
			s.after.addAll(model.after);
			s.invariantsGiven = true;
		}
		s.symmetry |= model.symmetry;
		s.refines |= model.refines;
		s.checkDeadlock |= model.checkDeadlock;
		if (model.actionConstraint != null) {
			if (file.actionConstraint != null && !file.actionConstraint.equals(model.actionConstraint)) throw conflict("actionconstraint", file.actionConstraint, model.actionConstraint);
			s.actionConstraint = model.actionConstraint;
		}
		if (model.view != null) {
			if (file.view != null && !file.view.equals(model.view)) throw conflict("view", file.view, model.view);
			s.view = model.view;
		}
		if (model.init != null) {
			if (s.init != null && !s.init.equals(model.init)) throw conflict("init", s.init, model.init);
			s.init = model.init;
		}
		if (!model.symmetric.isEmpty())
			for (Map.Entry<String, Integer> e : s.objects.entrySet())
				if (e.getValue() > 0 && !model.symmetric.contains(e.getKey()))
					throw new IllegalArgumentException("symmetry applies to every pool, and class " + e.getKey() + " has a pool but no @tla(symmetry=\"true\")");
		return s;
	}

	private static <V> void agree(String what, Map<String, V> into, Map<String, V> from) {
		for (Map.Entry<String, V> e : from.entrySet()) {
			V v = into.get(e.getKey());
			if (v != null && !v.equals(e.getValue())) throw conflict(what + " " + e.getKey(), String.valueOf(v), String.valueOf(e.getValue()));
			into.put(e.getKey(), e.getValue());
		}
	}

	private static IllegalArgumentException conflict(String what, String file, String model) {
		return new IllegalArgumentException("the settings file and the model's @tla annotations disagree on " + what + ": " + file + " in the file, " + model + " in the model");
	}

	private static void need(List<String> w, int min, int max) {
		if (w.size() < min || w.size() > max) throw new IllegalArgumentException("wrong number of words in: " + String.join(" ", w));
	}

	/**
	 * The default environment: 2 objects of each concrete class, Integer 0..2, String 'a' and 'b',
	 * object arguments the existing objects or undefined, a step "new C" for each class and a step
	 * "call C::op" for each operation that is not a query (a SOIL body, or none: then refused), an
 * override being reached by dispatch, every
	 * Integer and String attribute bounded by its domain, invariants in every state.
	 */
	static Settings defaults(MModel model) {
		Settings s = new Settings();
		s.domains.put("Integer", new ArrayList<>(Arrays.asList("0..2")));
		s.domains.put("String", new ArrayList<>(Arrays.asList("'a'", "'b'")));
		s.bounds.put("Integer", s.domains.get("Integer"));
		s.bounds.put("String", s.domains.get("String"));
		Map<String, MClass> classes = new TreeMap<>();
		for (MClass c : model.classes()) classes.put(c.name(), c);
		for (MClass c : classes.values()) {
			if (!c.isAbstract() && !(c instanceof MAssociationClass)) {
				s.objects.put(c.name(), 2);
				s.steps.add(new Step("new", c.name(), null));
			}
			s.domains.put(c.name(), new ArrayList<>(Arrays.asList("objects", "undefined")));
		}
		for (MClass c : classes.values()) {
			Map<String, MOperation> ops = new LinkedHashMap<>();
			for (MOperation op : c.operations()) ops.put(op.name(), op);
			for (MOperation op : ops.values()) {
				if (op.hasExpression()) continue; // a query operation: no step, expressions call it
				boolean inherited = false;
				for (MClass p : c.allParents()) if (p.operation(op.name(), false) != null) inherited = true;
				if (!inherited) s.steps.add(new Step("call", c.name(), op.name()));
			}
		}
		return s;
	}

	/** The settings as a file read() reads back. */
	String text() {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<String, Integer> e : objects.entrySet()) sb.append("objects ").append(e.getKey()).append(' ').append(e.getValue()).append('\n');
		for (Map.Entry<String, List<String>> e : domains.entrySet())
			sb.append("domain ").append(e.getKey()).append(' ').append(String.join(" ", e.getValue())).append('\n');
		for (Map.Entry<String, List<String>> e : params.entrySet()) {
			int dot = e.getKey().lastIndexOf('.');
			sb.append("param ").append(e.getKey(), 0, dot).append(' ').append(e.getKey().substring(dot + 1)).append(' ')
					.append(String.join(" ", e.getValue())).append('\n');
		}
		for (Step st : steps) sb.append(st).append('\n');
		for (String c : contracts) sb.append("contract ").append(c).append('\n');
		sb.append("invariants ").append(invariants).append(after.isEmpty() ? "" : " " + String.join(" ", after)).append('\n');
		if (!skip.isEmpty()) sb.append("skip ").append(String.join(" ", skip)).append('\n');
		for (Map.Entry<String, List<String>> e : bounds.entrySet())
			sb.append("bound ").append(e.getKey()).append(' ').append(String.join(" ", e.getValue())).append('\n');
		if (symmetry) sb.append("symmetry\n");
		if (refines) sb.append("refines atomic\n");
		if (init != null) sb.append("init ").append(init).append('\n');
		if (actionConstraint != null) sb.append("actionconstraint ").append(actionConstraint).append('\n');
		if (view != null) sb.append("view ").append(view).append('\n');
		if (checkDeadlock) sb.append("checkdeadlock\n");
		return sb.toString();
	}
}
