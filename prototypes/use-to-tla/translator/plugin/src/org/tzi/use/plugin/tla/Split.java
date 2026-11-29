package org.tzi.use.plugin.tla;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.ocl.expr.VarDecl;
import org.tzi.use.uml.sys.soil.MBlockStatement;
import org.tzi.use.uml.sys.soil.MConditionalExecutionStatement;
import org.tzi.use.uml.sys.soil.MIterationStatement;
import org.tzi.use.uml.sys.soil.MLabelledStatement;
import org.tzi.use.uml.sys.soil.MSequenceStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.uml.sys.soil.MWhileStatement;

/**
 * Rewrites each operation whose SOIL body holds a label ({@code label L: stmt}) into the segment
 * form: a call class {@code C} + {@code O} + {@code Call} that holds {@code pc}, the receiver,
 * the parameters and the locals, with one atomic operation per segment, guarded on {@code pc}.
 * The statements before the first label form the entry segment. The settings line
 * {@code calls C::o N} becomes a pool of N call records and one step per segment. An operation
 * that holds no label and that no calls line names is copied byte for byte.
 *
 * The rewrite works on the model's text: everything but the labelled operations is copied byte
 * for byte, and each segment keeps the author's text of its statements, with the names of the
 * receiver, the parameters and the locals replaced. The compiled model decides which operations
 * hold a label and checks the text's reading of each body. Only straight-line bodies are
 * handled: a label must prefix a statement of the body's top-level sequence, and the body holds
 * no while loop.
 */
final class Split {

	enum Kind { IDENT, STRING, NUMBER, SYMBOL }

	/** A token of the model text, with its offsets. */
	record Tok(Kind kind, String text, int start, int end) {
		boolean is(String s) {
			return text.equals(s) && kind != Kind.STRING;
		}
	}

	sealed interface Exit permits Goto, Done {}

	record Goto(String label) implements Exit {}

	record Done() implements Exit {}

	/** A top-level statement of a body, as token indices, first and last inclusive. */
	record Stmt(String label, int from, int to) {}

	record Segment(String label, boolean entry, List<Stmt> stmts, Exit exit) {}

	record Field(String name, String type) {}

	/** A pre- or postcondition: its name (null for none) and its expression as token indices. */
	record Clause(boolean pre, String name, int from, int to) {}

	/** A labelled operation: its call class, its segments, and the span of its declaration. */
	record Labelled(MClass cls, MOperation op, String callClass, List<Field> fields, List<Segment> segments,
			List<Clause> clauses, int from, int to, int classEnd) {

		String opName(Segment s) {
			return op.name() + "_" + s.label();
		}
	}

	record Result(String model, Settings settings, List<Labelled> ops) {}

	static final String ENTRY = "entry";

	private static final Set<String> NOT_OPERAND = Set.of("and", "or", "xor", "not", "implies", "if", "then", "else",
			"let", "in", "div", "mod");

	private final String text;
	private final List<Tok> toks;

	private Split(String text) {
		this.text = text;
		this.toks = lex(text);
	}

	/**
	 * The segment form of the model and settings, or null if no operation holds a label or is
	 * named by a calls line. An operation with no label that a calls line names becomes a call
	 * class with one segment, so removing every label from a body keeps the settings valid.
	 */
	static Result run(MModel model, String text, Settings in) {
		Split sp = new Split(text);
		Set<String> called = new HashSet<>();
		for (Settings.Step st : in.steps) if (st.kind.equals("calls")) called.add(st.cls + "::" + st.op);
		List<Labelled> ops = new ArrayList<>();
		for (MClass c : model.classes())
			for (MOperation op : c.operations())
				if (op.cls() == c && op.hasStatement() && (hasLabel(op.getStatement()) || called.contains(c.name() + "::" + op.name())))
					ops.add(sp.labelled(c, op));
		if (ops.isEmpty()) return null;
		ops.sort(Comparator.comparingInt(Labelled::from));
		return new Result(sp.model(ops), settings(in, ops), ops);
	}

	static boolean hasLabel(MStatement s) {
		if (s instanceof MLabelledStatement) return true;
		for (MStatement c : children(s)) if (hasLabel(c)) return true;
		return false;
	}

	private static List<MStatement> children(MStatement s) {
		List<MStatement> l = new ArrayList<>();
		if (s instanceof MSequenceStatement q) l.addAll(q.getStatements());
		else if (s instanceof MBlockStatement b) l.add(b.getBody());
		else if (s instanceof MConditionalExecutionStatement i) {
			l.add(i.getThenStatement());
			if (i.getElseStatement() != null) l.add(i.getElseStatement());
		} else if (s instanceof MWhileStatement w) l.add(w.getBody());
		else if (s instanceof MIterationStatement f) l.add(f.getBody());
		else if (s instanceof MLabelledStatement b) l.add(b.getStatement());
		return l;
	}

	private static boolean hasWhile(MStatement s) {
		if (s instanceof MWhileStatement) return true;
		for (MStatement c : children(s)) if (hasWhile(c)) return true;
		return false;
	}

	private static IllegalArgumentException refuse(MClass c, MOperation op, String why) {
		return new IllegalArgumentException("split refused " + c.name() + "::" + op.name() + ": " + why);
	}

	// ---------------------------------------------------------------- reading one operation

	private Labelled labelled(MClass c, MOperation op) {
		MStatement body = op.getStatement();
		List<VarDecl> locals = new ArrayList<>();
		if (body instanceof MBlockStatement b) {
			locals.addAll(b.getVariableDeclarations());
			body = b.getBody();
		}
		List<MStatement> top = body instanceof MSequenceStatement q ? q.getStatements() : List.of(body);
		List<String> modelLabels = new ArrayList<>();
		for (MStatement s : top) {
			MStatement inner = s instanceof MLabelledStatement l ? l.getStatement() : s;
			if (hasLabel(inner)) throw refuse(c, op, "a label inside an if, a for or a nested block is not handled yet:"
					+ " only a statement of the body's top-level sequence may carry a label");
			if (s instanceof MLabelledStatement l) modelLabels.add(l.getName());
		}
		if (hasWhile(body)) throw refuse(c, op, "a while loop in a labelled body is not handled yet");

		int[] cls = classSpan(c);
		int name = -1;
		for (int i = cls[0]; i < cls[1] && name < 0; i++)
			if (toks.get(i).is(op.name()) && toks.get(i + 1).is("(") && !isAccess(toks.get(i - 1))) name = i;
		if (name < 0) throw refuse(c, op, "its declaration is not found in the model text");
		int from = name;
		while (from > 0 && toks.get(from - 1).is(")") && annotationStart(from - 1) >= 0) from = annotationStart(from - 1);
		int begin = name;
		while (!toks.get(begin).is("begin")) begin++;
		int end = close(begin);

		List<Stmt> stmts = new ArrayList<>();
		int i = begin + 1;
		while (i < end) {
			int j = i;
			int depth = 0;
			while (j < end && !(depth == 0 && toks.get(j).is(";"))) depth += delta(toks.get(j++));
			if (toks.get(i).is("declare")) {
				// the locals and their types come from the compiled body
			} else if (toks.get(i).is("label") && toks.get(i + 2).is(":")) stmts.add(new Stmt(toks.get(i + 1).text(), i + 3, j - 1));
			else stmts.add(new Stmt(null, i, j - 1));
			i = j + 1;
		}
		List<String> textLabels = stmts.stream().filter(s -> s.label() != null).map(Stmt::label).toList();
		if (stmts.size() != top.size() || !textLabels.equals(modelLabels))
			throw refuse(c, op, "the text of the body does not read as the compiled body");

		List<Clause> clauses = new ArrayList<>();
		int k = end + 1;
		while (toks.get(k).is("pre") || toks.get(k).is("post")) {
			boolean pre = toks.get(k).is("pre");
			String cn = toks.get(k + 1).is(":") ? null : toks.get(k + 1).text();
			int e = k + (cn == null ? 2 : 3);
			int f = e;
			int depth = 0;
			while (!(depth == 0 && endsClause(f))) depth += delta(toks.get(f++));
			clauses.add(new Clause(pre, cn, e, f - 1));
			k = f;
		}

		List<Segment> segs = new ArrayList<>();
		String label = stmts.get(0).label() != null ? stmts.get(0).label() : ENTRY;
		List<Stmt> cur = new ArrayList<>();
		for (Stmt s : stmts) {
			if (s.label() != null && !cur.isEmpty()) {
				segs.add(new Segment(label, segs.isEmpty(), cur, new Goto(s.label())));
				cur = new ArrayList<>();
			}
			if (s.label() != null) label = s.label();
			cur.add(s);
		}
		segs.add(new Segment(label, segs.isEmpty(), cur, new Done()));
		List<String> seen = new ArrayList<>();
		for (Segment s : segs) {
			if (s.label().equals("done") || seen.contains(s.label())) throw refuse(c, op, "the label " + s.label() + " is reserved or used twice");
			seen.add(s.label());
		}

		List<Field> fields = new ArrayList<>(List.of(new Field("pc", "String"), new Field("target", c.name())));
		for (VarDecl d : op.paramList()) fields.add(new Field(d.name(), d.type().toString()));
		for (VarDecl d : locals) fields.add(new Field(d.name(), d.type().toString()));
		if (op.hasResultType()) fields.add(new Field("result", op.resultType().toString()));
		List<String> names = new ArrayList<>();
		for (Field f : fields) {
			if (names.contains(f.name())) throw refuse(c, op, "the name " + f.name() + " is used twice among pc, target, the parameters and the locals");
			names.add(f.name());
		}
		for (Clause cl : clauses)
			for (int t = cl.from(); t <= cl.to(); t++)
				if (toks.get(t).is("@")) throw refuse(c, op, "a postcondition with @pre is not handled yet");
		String call = c.name() + Character.toUpperCase(op.name().charAt(0)) + op.name().substring(1) + "Call";
		return new Labelled(c, op, call, fields, segs, clauses, from, clauses.isEmpty() ? end : clauses.get(clauses.size() - 1).to(), cls[1]);
	}

	/** The token indices of the class header's name and of the class's closing end. */
	private int[] classSpan(MClass c) {
		for (int i = 0; i + 1 < toks.size(); i++)
			if ((toks.get(i).is("class") || toks.get(i).is("associationclass")) && toks.get(i + 1).is(c.name())) {
				int j = i + 2;
				int depth = 0;
				while (!(depth == 0 && toks.get(j).is("end"))) depth += delta(toks.get(j++));
				return new int[] { i + 1, j };
			}
		throw new IllegalArgumentException("split: class " + c.name() + " is not found in the model text");
	}

	/** The index of the @ that starts the annotation closed by the ) at close, or -1. */
	private int annotationStart(int close) {
		int depth = 0;
		for (int i = close; i >= 0; i--) {
			if (toks.get(i).is(")")) depth++;
			else if (toks.get(i).is("(") && --depth == 0) return i >= 2 && toks.get(i - 2).is("@") ? i - 2 : -1;
		}
		return -1;
	}

	private static boolean isAccess(Tok t) {
		return t.is(".") || t.is("->") || t.is("::");
	}

	private static int delta(Tok t) {
		if (t.kind() == Kind.STRING) return 0;
		switch (t.text()) {
		case "begin": case "if": case "while": case "for": case "(": case "[": case "{": return 1;
		case "end": case "endif": case ")": case "]": case "}": return -1;
		default: return 0;
		}
	}

	private int close(int open) {
		int depth = 0;
		for (int i = open; i < toks.size(); i++) {
			depth += delta(toks.get(i));
			if (depth == 0) return i;
		}
		throw new IllegalArgumentException("split: unbalanced text after offset " + toks.get(open).start());
	}

	/** Whether token f no longer belongs to the expression of a pre- or postcondition. */
	private boolean endsClause(int f) {
		Tok t = toks.get(f);
		if (t.is("pre") || t.is("post") || t.is("end") || t.is("constraints") || t.is("statemachines") || t.is("@")) return true;
		if (t.kind() != Kind.IDENT || !toks.get(f + 1).is("(")) return false;
		Tok p = toks.get(f - 1);
		boolean operand = p.kind() == Kind.STRING || p.kind() == Kind.NUMBER || p.is(")") || p.is("]") || p.is("}")
				|| p.kind() == Kind.IDENT && !NOT_OPERAND.contains(p.text());
		return operand;
	}

	// ---------------------------------------------------------------- writing

	record Edit(int start, int stop, String with) {}

	private String model(List<Labelled> ops) {
		List<Edit> edits = new ArrayList<>();
		for (Labelled l : ops) {
			int start = lineStart(toks.get(l.from()).start());
			Tok kw = toks.get(l.from() - 1);
			boolean onlyOps = l.cls().operations().stream().allMatch(o -> ops.stream().anyMatch(x -> x.op() == o));
			if (onlyOps && kw.is("operations") && indent(kw.start()) == kw.start() - lineStart(kw.start())) start = lineStart(kw.start());
			edits.add(new Edit(start, lineEnd(toks.get(l.to()).end()), ""));
			int at = lineEnd(toks.get(l.classEnd()).end());
			edits.add(new Edit(at, at, "\n" + callClass(l)));
		}
		edits.sort(Comparator.comparingInt(Edit::start));
		StringBuilder out = new StringBuilder();
		int at = 0;
		for (Edit e : edits) {
			if (e.start() < at) throw new IllegalArgumentException("split: overlapping edits at offset " + e.start());
			out.append(text, at, e.start()).append(e.with());
			at = e.stop();
		}
		return out.append(text, at, text.length()).toString();
	}

	private String callClass(Labelled l) {
		StringBuilder b = new StringBuilder("class ").append(l.callClass()).append("\nattributes\n");
		for (Field f : l.fields()) b.append("  ").append(f.name()).append(" : ").append(f.type()).append('\n');
		b.append("operations\n");
		boolean first = true;
		for (Segment s : l.segments()) {
			if (!first) b.append('\n');
			first = false;
			Map<String, String> ren = renames(l, s.entry());
			b.append("  ").append(l.opName(s)).append('(');
			if (s.entry()) {
				List<String> ps = new ArrayList<>(List.of("target : " + l.cls().name()));
				for (VarDecl d : l.op().paramList()) ps.add(d.name() + " : " + d.type());
				b.append(String.join(", ", ps));
			}
			b.append(")\n  begin\n");
			List<String> body = new ArrayList<>();
			if (s.entry()) {
				body.add("self.target := target");
				for (VarDecl d : l.op().paramList()) body.add("self." + d.name() + " := " + d.name());
			}
			for (Stmt st : s.stmts()) body.add(rewrite(l, st.from(), st.to(), ren, "    "));
			body.add("self.pc := '" + (s.exit() instanceof Goto g ? g.label() : "done") + "'");
			b.append("    ").append(String.join(";\n    ", body)).append("\n  end\n");
			if (s.entry()) {
				b.append("  pre fresh: self.pc.isUndefined()\n  pre target: target.isDefined()\n");
				for (Clause c : l.clauses())
					if (c.pre()) b.append("  pre").append(c.name() == null ? "" : " " + c.name()).append(": ")
							.append(rewrite(l, c.from(), c.to(), ren, "  ")).append('\n');
			} else b.append("  pre at").append(Character.toUpperCase(s.label().charAt(0))).append(s.label().substring(1))
					.append(": self.pc = '").append(s.label()).append("'\n");
			if (s.exit() instanceof Done)
				for (Clause c : l.clauses())
					if (!c.pre()) b.append("  post").append(c.name() == null ? "" : " " + c.name()).append(": self.pc = 'done' implies (")
							.append(rewrite(l, c.from(), c.to(), renames(l, false), "  ")).append(")\n");
		}
		return b.append("end\n").toString();
	}

	/**
	 * The names a segment replaces. The entry step has the operation's parameters and the receiver
	 * as its own parameters, so there only the locals move to the record.
	 */
	private static Map<String, String> renames(Labelled l, boolean entry) {
		Map<String, String> m = new LinkedHashMap<>();
		m.put("self", entry ? "target" : "self.target");
		for (Field f : l.fields().subList(2, l.fields().size())) m.put(f.name(), "self." + f.name());
		if (entry) for (VarDecl d : l.op().paramList()) m.remove(d.name());
		return m;
	}

	/** The source text of tokens from..to with the names replaced, its later lines re-indented to ind. */
	private String rewrite(Labelled l, int from, int to, Map<String, String> ren, String ind) {
		StringBuilder b = new StringBuilder();
		Set<String> params = Set.copyOf(l.op().paramNames());
		for (int i = from; i <= to; i++) {
			Tok t = toks.get(i);
			if (i > from) b.append(text, toks.get(i - 1).end(), t.start());
			boolean name = t.kind() == Kind.IDENT && !isAccess(toks.get(i - 1)) && !toks.get(i - 1).is("@");
			String key = t.text();
			if (name && (ren.containsKey(key) || params.contains(key))) {
				Tok n = toks.get(i + 1);
				if (n.is("|") || n.is(":"))
					throw refuse(l.cls(), l.op(), "the name " + key + " is bound again inside the body");
				if (params.contains(key) && n.is(":=")) throw refuse(l.cls(), l.op(), "the body assigns the parameter " + key);
			}
			b.append(name && ren.containsKey(key) ? ren.get(key) : t.text());
		}
		int base = indent(toks.get(from).start());
		String[] lines = b.toString().split("\n", -1);
		StringBuilder r = new StringBuilder(lines[0]);
		for (int i = 1; i < lines.length; i++) {
			String ln = lines[i];
			int strip = 0;
			while (strip < base && strip < ln.length() && ln.charAt(strip) == ' ') strip++;
			r.append('\n').append(ind).append(ln.substring(strip));
		}
		return r.toString();
	}

	private int lineStart(int off) {
		int i = off;
		while (i > 0 && text.charAt(i - 1) != '\n') i--;
		return i;
	}

	private int lineEnd(int off) {
		int i = text.indexOf('\n', off);
		return i < 0 ? text.length() : i + 1;
	}

	/** The number of spaces that start the line holding offset off. */
	private int indent(int off) {
		int s = lineStart(off);
		int i = s;
		while (i < text.length() && text.charAt(i) == ' ') i++;
		return i - s;
	}

	// ---------------------------------------------------------------- settings

	private static Settings settings(Settings in, List<Labelled> ops) {
		Settings out = Settings.parse(in.text().lines().toList(), "settings");
		out.steps.clear();
		for (Settings.Step st : in.steps) {
			Labelled l = find(ops, st.cls, st.op);
			if (!st.kind.equals("calls")) {
				if (l != null) throw new IllegalArgumentException("split: " + st + " names a labelled operation; use calls " + st.cls + "::" + st.op + " N");
				out.steps.add(st);
				continue;
			}
			if (l == null) throw new IllegalArgumentException("split: " + st + " names no operation with a SOIL body");
			out.objects.put(l.callClass(), st.count);
			out.domains.putIfAbsent(l.cls().name(), new ArrayList<>(List.of("objects")));
			for (Segment s : l.segments())
				out.steps.add(s.entry() ? new Settings.Step("new-call", l.callClass(), l.opName(s))
						: new Settings.Step("call", l.callClass(), l.opName(s)));
		}
		for (Labelled l : ops) {
			String q = l.cls().name() + "::" + l.op().name();
			if (in.steps.stream().noneMatch(st -> st.kind.equals("calls") && q.equals(st.cls + "::" + st.op)))
				throw new IllegalArgumentException("split: " + q + " holds a label but no settings line calls " + q + " N");
			for (String p : List.copyOf(out.params.keySet()))
				if (p.startsWith(q + "."))
					out.params.put(l.callClass() + "::" + l.opName(l.segments().get(0)) + p.substring(q.length()), out.params.remove(p));
			if (out.contracts.contains(q) || out.after.contains(q) || out.skip.stream().anyMatch(s -> s.startsWith(q + "::")))
				throw new IllegalArgumentException("split: contract, invariants after and skip of the labelled " + q + " are not handled yet");
		}
		return out;
	}

	private static Labelled find(List<Labelled> ops, String cls, String op) {
		for (Labelled l : ops) if (l.cls().name().equals(cls) && l.op().name().equals(op)) return l;
		return null;
	}

	// ---------------------------------------------------------------- lexing

	static List<Tok> lex(String s) {
		List<Tok> l = new ArrayList<>();
		int i = 0;
		while (i < s.length()) {
			char c = s.charAt(i);
			if (Character.isWhitespace(c)) i++;
			else if (s.startsWith("--", i) || s.startsWith("//", i)) i = s.indexOf('\n', i) < 0 ? s.length() : s.indexOf('\n', i);
			else if (s.startsWith("/*", i)) i = s.indexOf("*/", i + 2) < 0 ? s.length() : s.indexOf("*/", i + 2) + 2;
			else {
				int j = i + 1;
				Kind k = Kind.SYMBOL;
				if (Character.isLetter(c) || c == '_') {
					k = Kind.IDENT;
					while (j < s.length() && (Character.isLetterOrDigit(s.charAt(j)) || s.charAt(j) == '_')) j++;
				} else if (Character.isDigit(c)) {
					k = Kind.NUMBER;
					while (j < s.length() && Character.isDigit(s.charAt(j))) j++;
				} else if (c == '\'' || c == '"') {
					k = Kind.STRING;
					while (j < s.length() && s.charAt(j) != c) j += s.charAt(j) == '\\' ? 2 : 1;
					j++;
				} else for (String op : List.of(":=", "->", "::", "<>", "<=", ">=", ".."))
					if (s.startsWith(op, i)) j = i + 2;
				l.add(new Tok(k, s.substring(i, Math.min(j, s.length())), i, Math.min(j, s.length())));
				i = j;
			}
		}
		l.add(new Tok(Kind.SYMBOL, "", s.length(), s.length()));
		return l;
	}
}
