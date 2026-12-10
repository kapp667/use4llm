package org.tzi.use.plugin.tla;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import java.io.PrintWriter;
import java.io.StringWriter;

import org.tzi.use.parser.SemanticException;
import org.tzi.use.parser.Symtable;
import org.tzi.use.parser.ocl.OCLCompiler;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.expr.VarDecl;
import org.tzi.use.uml.sys.soil.MBlockStatement;
import org.tzi.use.uml.sys.soil.MConditionalExecutionStatement;
import org.tzi.use.uml.sys.soil.MIterationStatement;
import org.tzi.use.uml.sys.soil.MAwaitStatement;
import org.tzi.use.uml.sys.soil.MEitherStatement;
import org.tzi.use.uml.sys.soil.MWithStatement;
import org.tzi.use.uml.sys.soil.MGotoStatement;
import org.tzi.use.uml.sys.soil.MLabelledStatement;
import org.tzi.use.uml.sys.soil.MSequenceStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.uml.sys.soil.MWhileStatement;
import org.tzi.use.uml.sys.soil.MAttributeAssignmentStatement;
import org.tzi.use.uml.sys.soil.MNewObjectStatement;
import org.tzi.use.uml.sys.soil.MObjectOperationCallStatement;
import org.tzi.use.uml.sys.soil.MRValue;
import org.tzi.use.uml.sys.soil.MRValueNewObject;
import org.tzi.use.uml.sys.soil.MRValueOperationCall;
import org.tzi.use.uml.sys.soil.MVariableAssignmentStatement;

/**
 * Rewrites each operation whose SOIL body holds a label ({@code label L: stmt}) into the segment
 * form: a call class {@code C} + {@code O} + {@code Call} that holds {@code pc}, the receiver,
 * the parameters and the locals, with one atomic operation per segment, guarded on {@code pc}.
 * The statements before the first label form the entry segment. When the body starts with a
 * label that a jump returns to, the entry segment runs that label's code and the label keeps a
 * segment of its own for the jump. The settings line
 * {@code calls C::o N} becomes a pool of N call records and one step per segment. An operation
 * that holds no label and that no calls line names is copied byte for byte.
 *
 * The rewrite works on the model's text: everything but the labelled operations is copied byte
 * for byte, and each segment keeps the author's text of its statements, with the names of the
 * receiver, the parameters and the locals replaced. The compiled model decides which operations
 * hold a label and checks the text's reading of each body. A label may prefix a statement of
 * the body, of a branch of an if, or of a while body (rule 4 of the notation): a labelled while
 * becomes a segment that tests its condition, and an if whose branches hold a label ends its
 * segment in each branch. A postcondition's e@pre reads a field pre_i, which the entry step
 * stores. A label inside a for or a nested block with declarations is refused. An
 * {@code await c} in the body, a branch of an if or a while body, labelled or not, starts a
 * segment whose guard holds c as a precondition, so a call whose c is false cannot take that step,
 * as PlusCal's {@code await}. An unlabelled await is {@code AwaitK}, K its rank among the body's
 * awaits, and an unlabelled statement after an if that holds an await is {@code AfterK}. These
 * are no step boundaries: a call runs through an await that holds, as USE does, so a jump to
 * {@code AfterK} runs its code in the same step and a jump to {@code AwaitK} runs its code when
 * c holds, and stops the call at {@code AwaitK} only when c is false. An unlabelled while that
 * holds an await would then loop inside one step, which is not translated: it is refused, and
 * a label on it makes each turn a step. An await inside a nested block is refused.
 *
 * A {@code process} operation (PlusCal's process) has no call class: its class C is the process
 * set, each instance of C in the initial state is a process, self stays self, and pc and the
 * locals become attributes of C, pc starting at the body's first label. Each label is one
 * operation of C, guarded on pc, and a step of each process; fair and fair+ give weak and strong
 * fairness per process. A step that can create an instance of a process class, through any chain
 * of calls, the init operation's included, is refused: a PlusCal process set is fixed at Init. An
 * await of a process must be the first statement of its step, right after its label: USE keeps
 * what a step ran before a false await, while PlusCal blocks the whole step.
 *
 * An operation that holds a label and that a process body or a procedure calls is a procedure
 * (PlusCal's procedure). Each process class that reaches it holds its frame, one attribute per
 * receiver, parameter and local, and a stack of records [pc, procedure]. The call fills the frame,
 * pushes the label that follows the call and sets pc to the procedure's first label. Each label of
 * the procedure is one operation of the process class, guarded on pc. The end of the body pops the
 * stack and sets pc to the label it held. Recursion, a result type, a body that does not start
 * with a label, a call that ends a procedure's body, and a call that no label, goto, end of a
 * loop turn or end of the body follows on any branch (rules 18 and 19) are refused.
 */
final class Split {

	enum Kind { IDENT, STRING, NUMBER, SYMBOL }

	/** A token of the model text, with its offsets. */
	record Tok(Kind kind, String text, int start, int end) {
		boolean is(String s) {
			return text.equals(s) && kind != Kind.STRING;
		}
	}

	/** A statement of a body as the text reads it, with its tokens from..to inclusive. */
	sealed interface Node permits Plain, Lab, If, While, Goto, Await {
		int from();

		int to();
	}

	/** A statement that holds no label, copied as text. */
	record Plain(int from, int to) implements Node {}

	record Lab(String name, Node stmt, int from, int to) implements Node {}

	/** goto label: PlusCal's goto, a jump to the segment of label that ends the step. */
	record Goto(String label, int from, int to) implements Node {}

	/** await c, with c the tokens cFrom..cTo: PlusCal's await, a guard of the segment it starts. */
	record Await(int cFrom, int cTo, int from, int to) implements Node {}

	/** if c then A else B end, with c the tokens cFrom..cTo. */
	record If(int cFrom, int cTo, List<Node> then, List<Node> els, int from, int to) implements Node {}

	/** while c do A end, with c the tokens cFrom..cTo. */
	record While(int cFrom, int cTo, List<Node> body, int from, int to) implements Node {}

	/** The code of a segment: a statement's text, a branch on a condition's text, or a jump that sets pc. */
	sealed interface Code permits Text, Branch, Jump, Guard {}

	record Text(int from, int to) implements Code {}

	record Branch(int cFrom, int cTo, List<Code> then, List<Code> els) implements Code {}

	record Jump(String label) implements Code {}

	/** The condition c of an await, the tokens cFrom..cTo, which heads the code of the segment it starts. */
	record Guard(int cFrom, int cTo) implements Code {}

	record Segment(String label, boolean entry, List<Code> body) {
		boolean exitsDone() {
			return exitsDone(body);
		}

		private static boolean exitsDone(List<Code> code) {
			for (Code c : code)
				if (c instanceof Jump j && j.label().equals(DONE) || c instanceof Branch b && (exitsDone(b.then()) || exitsDone(b.els())))
					return true;
			return false;
		}
	}

	/** An e@pre of the postconditions: e is the tokens from..to, and the entry stores it in field. */
	record AtPre(String field, String key, int from, int to) {}

	record Field(String name, String type) {}

	/** A pre- or postcondition: its name (null for none) and its expression as token indices. */
	record Clause(boolean pre, String name, int from, int to) {}

	/** A labelled operation: its call class, its segments, and the span of its declaration. */
	record Labelled(MClass cls, MOperation op, boolean process, boolean reuse, String callClass, List<Field> fields, List<Segment> segments,
			List<Clause> clauses, List<AtPre> atPres, int from, int to, int classEnd) {

		String opName(Segment s) {
			return op.name() + "_" + s.label();
		}
	}

	record Result(String model, Settings settings, List<Labelled> ops) {}

	static final String ENTRY = "entry";
	static final String DONE = "done";

	private static final Set<String> NOT_OPERAND = Set.of("and", "or", "xor", "not", "implies", "if", "then", "else",
			"let", "in", "div", "mod");

	private final String text;
	private final List<Tok> toks;
	/**
	 * The procedures: each labelled operation that a process step calls, directly or from another
	 * procedure, read stepwise as PlusCal's procedure, and the procedures each process class reaches.
	 */
	private final Map<MOperation, Labelled> procs = new LinkedHashMap<>();
	private final Map<MClass, List<MOperation>> procsOf = new LinkedHashMap<>();
	private final Map<String, MOperation> procNames = new HashMap<>();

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
		Set<String> reused = new HashSet<>();
		for (Settings.Step st : in.steps)
			if (st.kind.equals("calls")) {
				called.add(st.cls + "::" + st.op);
				if (st.reuse) reused.add(st.cls + "::" + st.op);
			}
		for (MClass c : model.classes())
			for (MOperation op : c.operations())
				if (op.cls() == c && op.isProcess() && op.hasStatement()) {
					List<MOperation> reached = new ArrayList<>();
					procedures(model, c, op, op.getStatement(), new ArrayList<>(), reached);
					if (!reached.isEmpty()) sp.procsOf.put(c, reached);
					for (MOperation q : reached) sp.procNames.put(q.name(), q);
				}
		for (MOperation q : Set.copyOf(sp.procNames.values())) {
			if (sp.procNames.get(q.name()) != q)
				throw refuse((MClass) q.cls(), q, "another procedure has the same name; procedure names must be unique");
			for (MClass k : model.classes())
				for (MOperation o : k.operations())
					if (o.name().equals(q.name()) && o != q && !k.isSubClassifierOf((MClass) q.cls()))
						throw refuse((MClass) q.cls(), q, "it is a procedure and " + k.name() + "::" + o.name() + " has the same name; procedure names must be unique in the model");
			if (called.contains(q.cls().name() + "::" + q.name()))
				throw refuse((MClass) q.cls(), q, "a procedure, which a process step calls, cannot also be named by a calls line");
		}
		for (MOperation q : sp.procNames.values()) sp.procs.put(q, null);
		for (MOperation q : List.copyOf(sp.procs.keySet())) sp.procs.put(q, sp.labelled(model, (MClass) q.cls(), q, false, true));
		List<Labelled> ops = new ArrayList<>();
		for (MClass c : model.classes())
			for (MOperation op : c.operations())
				if (op.cls() == c && op.hasStatement() && !sp.procs.containsKey(op) && (op.isProcess() || hasLabel(op.getStatement()) || awaits(op.getStatement()) > 0 || called.contains(c.name() + "::" + op.name())))
					ops.add(sp.labelled(model, c, op, reused.contains(c.name() + "::" + op.name()), false));
		if (ops.isEmpty()) return null;
		processes(model, in, ops);
		ops.sort(Comparator.comparingInt(Labelled::from));
		for (Labelled l : ops) // pc is one attribute: the labels of a process and of its procedures are distinct, as PlusCal requires
			if (l.process()) {
				Set<String> seen = new HashSet<>();
				for (Labelled q : sp.procsOf(l))
					for (Segment s : q.segments())
						if (!seen.add(s.label()) || l.segments().stream().anyMatch(x -> x.label().equals(s.label())))
							throw refuse(q.cls(), q.op(), "the label " + s.label() + " is also a label of " + l.cls().name() + "::" + l.op().name() + " or of another procedure it calls; PlusCal needs distinct labels");
			}
		return new Result(sp.model(ops), sp.settings(in, ops), ops);
	}

	/**
	 * The procedures that statement s of op, run in a step of a process, calls: an operation that
	 * holds a label, called by a statement of a process body or of a procedure. They go to reached,
	 * each once, in the order of the calls; path holds the procedures open around s.
	 */
	private static void procedures(MModel model, MClass c, MOperation op, MStatement s, List<MOperation> path, List<MOperation> reached) {
		MRValue rv = s instanceof MVariableAssignmentStatement v ? v.getValue() : s instanceof MAttributeAssignmentStatement a ? a.getRValue() : null;
		Object call = rv instanceof MRValueOperationCall r ? r.getOperationCallStatement() : s;
		if (call instanceof MObjectOperationCallStatement pcs && pcs.getOperation().cls() instanceof MClass oc) {
			List<MOperation> is = impls(model, oc, pcs.getOperation().name());
			if (is.stream().anyMatch(o -> o.hasStatement() && !o.isProcess() && hasLabel(o.getStatement()))) {
				if (is.size() != 1) throw refuse(c, op, "the call " + pcs + " can run more than one operation, and one of them holds a label; a procedure call must run one operation");
				MOperation q = is.get(0);
				if (path.contains(q) || q == op) throw refuse((MClass) q.cls(), q, "it calls itself, directly or through other procedures; a recursive procedure is not translated");
				if (q.hasResultType()) throw refuse((MClass) q.cls(), q, "it holds a label and has a result type, and a procedure returns no value");
				if (!reached.contains(q)) reached.add(q);
				List<MOperation> p = new ArrayList<>(path);
				p.add(q);
				procedures(model, (MClass) q.cls(), q, q.getStatement(), p, reached);
			}
		}
		for (MStatement k : children(s)) procedures(model, c, op, k, path, reached);
	}

	/** The procedures that the process of l reaches. */
	private List<Labelled> procsOf(Labelled l) {
		List<Labelled> out = new ArrayList<>();
		for (MOperation q : procsOf.getOrDefault(l.cls(), List.of())) out.add(procs.get(q));
		return out;
	}

	/** The prefix of the attributes of the process class that hold q's frame, and of its step operations. */
	private static String prefix(Labelled q) {
		return q.cls().name() + "_" + q.op().name() + "_";
	}

	/** The name of the operation of process l that runs segment s of procedure q. */
	private static String procOpName(Labelled l, Labelled q, Segment s) {
		return l.op().name() + "_" + prefix(q) + s.label();
	}

	/** The procedure that the statement of tokens from..to calls, when it is a whole call of one: recv.name(args). */
	private Labelled procCall(int from, int to) {
		if (!toks.get(to).is(")")) return null;
		for (int o = from + 2; o < to; o++)
			if (toks.get(o).is("(") && close(o) == to && toks.get(o - 2).is(".") && procNames.containsKey(toks.get(o - 1).text())) {
				for (int i = from; i < o - 2; i++) if (toks.get(i).is(":=")) return null;
				return procs.get(procNames.get(toks.get(o - 1).text()));
			}
		return null;
	}

	/** Whether tokens from..to call a procedure. */
	private boolean mentionsProc(int from, int to) {
		for (int i = from + 1; i < to; i++)
			if (toks.get(i).kind() == Kind.IDENT && procNames.containsKey(toks.get(i).text()) && toks.get(i - 1).is(".") && toks.get(i + 1).is("("))
				return true;
		return false;
	}

	/**
	 * PlusCal rules 18 and 19, checked on every procedure call of the body, on branches a run may not
	 * take as well: a call is a statement of its own, and a label, a goto, the end of a while turn or
	 * the end of the body follows it, or follows the if that holds it. endOk: the end of l is such a place.
	 */
	private void placed(List<Node> l, boolean endOk, MClass c, MOperation op) {
		for (int i = 0; i < l.size(); i++) {
			Node n = l.get(i);
			while (n instanceof Lab lb) n = lb.stmt();
			boolean nextOk = i + 1 < l.size() ? l.get(i + 1) instanceof Lab || l.get(i + 1) instanceof Goto : endOk;
			if (n instanceof If f) {
				placed(f.then(), nextOk, c, op);
				placed(f.els(), nextOk, c, op);
			} else if (n instanceof While w) placed(w.body(), true, c, op);
			else if (n instanceof Plain p) {
				String t = text.substring(toks.get(p.from()).start(), toks.get(p.to()).end());
				if (procCall(p.from(), p.to()) != null && !nextOk)
					throw refuse(c, op, "the procedure call `" + t + "' is followed by no label, goto, end of a loop turn or end of the body, nor is the if that holds it (PlusCal rules 18 and 19); label the statement after it");
				if (procCall(p.from(), p.to()) == null && mentionsProc(p.from(), p.to()))
					throw refuse(c, op, "the procedure call in `" + t + "' is not a statement of its own in the body, a branch of an if or a while body; it is not translated");
			}
		}
	}

	/**
	 * The refusals of a model with process operations: no init operation, or a step that can create
	 * a process. Each settings step runs its operation as each class resolves it, and each process
	 * runs its process operation; none of them may reach a new of a process class through any chain
	 * of calls, the init operation included when a step calls it.
	 */
	private static void processes(MModel model, Settings in, List<Labelled> ops) {
		List<Labelled> procs = ops.stream().filter(Labelled::process).toList();
		if (procs.isEmpty()) return;
		Labelled p = procs.get(0);
		if (in.init == null)
			throw refuse(p.cls(), p.op(), "a process set is the instances of " + p.cls().name() + " in the initial state; give the model an init operation, @tla(init=\"C::op\")");
		List<MOperation> roots = new ArrayList<>();
		for (Settings.Step st : in.steps)
			if (st.op != null && model.getClass(st.cls) != null) roots.addAll(impls(model, model.getClass(st.cls), st.op));
		for (Labelled l : procs) roots.add(l.op());
		for (MOperation op : roots) {
			MClass k = creates(model, op, new HashSet<>());
			if (k != null) throw refuse((MClass) op.cls(), op, "it runs in a step and can create an instance of the process class " + k.name()
					+ ", directly or through a call, and a PlusCal process set is fixed at Init: only the init operation, run before the first step, creates processes (use4llm#35)");
		}
	}

	/** The operations a call of name on an object of class c can run: as c and each of its subclasses resolve it. */
	private static List<MOperation> impls(MModel model, MClass c, String name) {
		List<MOperation> l = new ArrayList<>();
		for (MClass k : model.classes()) {
			MOperation o = k == c || k.isSubClassifierOf(c) ? k.operation(name, true) : null;
			if (o != null && !l.contains(o)) l.add(o);
		}
		return l;
	}

	/** A process class that running op can create an instance of, through any chain of calls, or null. */
	private static MClass creates(MModel model, MOperation op, Set<MOperation> seen) {
		return seen.add(op) && op.hasStatement() ? creates(model, op.getStatement(), seen) : null;
	}

	private static MClass creates(MModel model, MStatement s, Set<MOperation> seen) {
		MRValue rv = s instanceof MVariableAssignmentStatement v ? v.getValue() : s instanceof MAttributeAssignmentStatement a ? a.getRValue() : null;
		MNewObjectStatement n = s instanceof MNewObjectStatement x ? x : rv instanceof MRValueNewObject r ? r.getNewObjectStatement() : null;
		if (n != null && org.tzi.use.uml.sys.MSystem.processOperation(n.getObjectClass()) != null) return n.getObjectClass();
		Object call = rv instanceof MRValueOperationCall r ? r.getOperationCallStatement() : s;
		if (call instanceof MObjectOperationCallStatement cs && cs.getOperation().cls() instanceof MClass oc)
			for (MOperation o : impls(model, oc, cs.getOperation().name())) {
				MClass k = creates(model, o, seen);
				if (k != null) return k;
			}
		for (MStatement c : children(s)) {
			MClass k = creates(model, c, seen);
			if (k != null) return k;
		}
		return null;
	}

	static boolean hasLabel(MStatement s) {
		if (s instanceof MLabelledStatement) return true;
		for (MStatement c : children(s)) if (hasLabel(c)) return true;
		return false;
	}

	private static int awaits(MStatement s) {
		int k = s instanceof MAwaitStatement ? 1 : 0;
		for (MStatement c : children(s)) k += awaits(c);
		return k;
	}

	private static int awaits(Node n) {
		if (n instanceof Await) return 1;
		if (n instanceof Lab l) return awaits(l.stmt());
		int k = 0;
		if (n instanceof If f) for (Node x : f.then()) k += awaits(x);
		if (n instanceof If f) for (Node x : f.els()) k += awaits(x);
		if (n instanceof While w) for (Node x : w.body()) k += awaits(x);
		return k;
	}

	/** Whether n holds an await that is not the statement of its own label, so that a statement of its step can run before it. */
	private static boolean lateAwait(Node n) {
		if (n instanceof Lab l) return !(l.stmt() instanceof Await) && lateAwait(l.stmt());
		if (n instanceof If f) return f.then().stream().anyMatch(Split::lateAwait) || f.els().stream().anyMatch(Split::lateAwait);
		if (n instanceof While w) return w.body().stream().anyMatch(Split::lateAwait);
		return n instanceof Await;
	}

	/** Whether n is an await, under labels or not. */
	private static boolean isAwait(Node n) {
		return n instanceof Await || n instanceof Lab l && isAwait(l.stmt());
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

	/** The labels of the compiled statement s, in text order. A label inside a for or a nested block with declarations is refused. */
	private static void labels(MStatement s, List<String> out, List<String> gotos, MClass c, MOperation op) {
		boolean nested = s instanceof MIterationStatement || s instanceof MBlockStatement b && !b.getVariableDeclarations().isEmpty();
		if (nested && hasLabel(s)) throw refuse(c, op, "a label inside a for or a nested block with declarations is not handled");
		if (nested && hasGoto(s)) throw refuse(c, op, "a goto inside a for or a nested block with declarations is not handled");
		if (s instanceof MBlockStatement && awaits(s) > 0) throw refuse(c, op, "an await inside a nested block is not handled");
		if ((s instanceof MEitherStatement || s instanceof MWithStatement) && endsInside(s))
			throw refuse(c, op, "a label or goto inside either or with is not translated: USE fails a step that would end inside them");
		if (s instanceof MLabelledStatement l) out.add(l.getName());
		if (s instanceof MGotoStatement g) gotos.add(g.getName());
		for (MStatement k : children(s)) labels(k, out, gotos, c, op);
	}

	/** Whether s holds a label or a goto, the branches of either and the body of with included. */
	private static boolean endsInside(MStatement s) {
		if (s instanceof MLabelledStatement || s instanceof MGotoStatement) return true;
		List<MStatement> l = s instanceof MEitherStatement e ? e.getBranches() : s instanceof MWithStatement w ? List.of(w.getBody()) : children(s);
		for (MStatement x : l) if (endsInside(x)) return true;
		return false;
	}

	private static boolean hasGoto(MStatement s) {
		if (s instanceof MGotoStatement) return true;
		for (MStatement c : children(s)) if (hasGoto(c)) return true;
		return false;
	}

	private static void labels(Node n, List<String> out, List<String> gotos) {
		if (n instanceof Goto g) gotos.add(g.label());
		else if (n instanceof Lab l) {
			out.add(l.name());
			labels(l.stmt(), out, gotos);
		} else if (n instanceof If f) {
			for (Node k : f.then()) labels(k, out, gotos);
			for (Node k : f.els()) labels(k, out, gotos);
		} else if (n instanceof While w) for (Node k : w.body()) labels(k, out, gotos);
	}

	/** What n holds that needs segments: "label", "goto", "await", or null for none. */
	private String jumps(Node n) {
		List<String> l = new ArrayList<>(), g = new ArrayList<>();
		labels(n, l, g);
		return !l.isEmpty() ? "label" : !g.isEmpty() ? "goto" : awaits(n) > 0 ? "await" : mentionsProc(n.from(), n.to()) ? "procedure call" : null;
	}

	/** Whether the code sets pc to label. */
	private static boolean jumpsTo(List<Code> code, String label) {
		for (Code c : code)
			if (c instanceof Jump j && j.label().equals(label) || c instanceof Branch b && (jumpsTo(b.then(), label) || jumpsTo(b.els(), label)))
				return true;
		return false;
	}

	private static IllegalArgumentException refuse(MClass c, MOperation op, String why) {
		return new IllegalArgumentException("split refused " + c.name() + "::" + op.name() + ": " + why);
	}

	// ---------------------------------------------------------------- reading one operation

	private Labelled labelled(MModel model, MClass c, MOperation op, boolean reuse, boolean procedure) {
		MStatement body = op.getStatement();
		List<VarDecl> locals = new ArrayList<>();
		if (body instanceof MBlockStatement b) {
			locals.addAll(b.getVariableDeclarations());
			body = b.getBody();
		}
		List<MStatement> top = body instanceof MSequenceStatement q ? q.getStatements() : List.of(body);
		List<String> modelLabels = new ArrayList<>(), modelGotos = new ArrayList<>();
		labels(body, modelLabels, modelGotos, c, op);

		int[] cls = classSpan(c);
		int name = -1;
		for (int i = cls[0]; i < cls[1] && name < 0; i++)
			if (toks.get(i).is(op.name()) && toks.get(i + 1).is("(") && !isAccess(toks.get(i - 1))) name = i;
		if (name < 0) throw refuse(c, op, "its declaration is not found in the model text");
		int from = name;
		boolean proc = op.isProcess();
		if (proc && toks.get(from - 1).is("process")) from--;
		if (proc && toks.get(from - 1).is("+") && toks.get(from - 2).is("fair")) from -= 2;
		else if (proc && toks.get(from - 1).is("fair")) from--;
		if (proc && !toks.get(from).is("fair") && !toks.get(from).is("process")) throw refuse(c, op, "its process keyword is not found in the model text");
		while (from > 0 && toks.get(from - 1).is(")") && annotationStart(from - 1) >= 0) from = annotationStart(from - 1);
		int begin = name;
		while (!toks.get(begin).is("begin")) begin++;
		int end = close(begin);

		int[] stop = new int[1];
		List<Node> stmts = new ArrayList<>(seq(begin + 1, stop));
		if (!stmts.isEmpty() && toks.get(stmts.get(0).from()).is("declare")) stmts.remove(0);
		List<String> textLabels = new ArrayList<>(), textGotos = new ArrayList<>();
		for (Node n : stmts) labels(n, textLabels, textGotos);
		if (stop[0] != end || stmts.size() != top.size() || !textLabels.equals(modelLabels) || !textGotos.equals(modelGotos))
			throw refuse(c, op, "the text of the body does not read as the compiled body");
		for (String g : textGotos) if (!textLabels.contains(g)) throw refuse(c, op, "goto " + g + " names no label of the body");
		int textAwaits = stmts.stream().mapToInt(Split::awaits).sum();
		if (textAwaits != awaits(body)) throw refuse(c, op, "the text of the body does not read as the compiled body");

		List<Clause> clauses = new ArrayList<>();
		int k = end + 1;
		while (toks.get(k).is("pre") || toks.get(k).is("post")) {
			boolean pre = toks.get(k).is("pre");
			String cn = toks.get(k + 1).is(":") ? null : toks.get(k + 1).text();
			int e = k + (cn == null ? 2 : 3);
			int f = e;
			int depth = 0;
			while (!(depth == 0 && endsClause(f))) depth += delta(f++);
			clauses.add(new Clause(pre, cn, e, f - 1));
			k = f;
		}
		if (proc && !clauses.isEmpty()) throw refuse(c, op, "a pre- or postcondition of a process operation is not translated");
		if (proc && (stmts.isEmpty() || !(stmts.get(0) instanceof Lab))) throw refuse(c, op, "the body of a process operation must start with a label");
		if (procedure && !clauses.isEmpty()) throw refuse(c, op, "a pre- or postcondition of a procedure is not translated");
		if (procedure && (stmts.isEmpty() || !(stmts.get(0) instanceof Lab))) throw refuse(c, op, "the body of a procedure must start with a label");
		if (procedure && stmts.stream().anyMatch(Split::lateAwait))
			throw refuse(c, op, "an await of a procedure must be the first statement of its step: put a label right before the await (label W: await c)");
		boolean stepwise = proc || procedure;
		if (stepwise && !procNames.isEmpty()) placed(stmts, true, c, op);
		if (proc && stmts.stream().anyMatch(Split::lateAwait))
			throw refuse(c, op, "an await of a process must be the first statement of its step: put a label right before the await (label W: await c), since USE keeps what the step ran before a false await and PlusCal blocks the whole step");

		Map<String, List<Code>> segs = new LinkedHashMap<>();
		named = new int[3];
		invented.clear();
		stmts = name(stmts);
		String entry = !stmts.isEmpty() && stmts.get(0) instanceof Lab lb && (stepwise || !isAwait(lb)) ? lb.name() : ENTRY;
		if (entry.equals(ENTRY)) segs.put(ENTRY, null);
		List<Code> code = segments(stmts, DONE, segs, c, op);
		if (entry.equals(ENTRY)) segs.put(ENTRY, code);
		Map<String, List<Code>> run = new LinkedHashMap<>();
		for (Map.Entry<String, List<Code>> e : segs.entrySet()) {
			Set<String> path = new HashSet<>();
			if (invented.contains(e.getKey())) path.add(e.getKey());
			run.put(e.getKey(), runThrough(e.getValue(), segs, path, c, op));
		}
		// An invented label that no step stops at, the statement after an if, keeps no segment.
		run.keySet().removeIf(lb -> invented.contains(lb) && run.values().stream().noneMatch(b -> jumpsTo(b, lb)));
		segs = run;
		List<Segment> segments = new ArrayList<>();
		// A jump back to the label that starts the body runs that label's segment without the entry's
		// setup and fresh guard: the entry gets a segment of its own with the same code.
		boolean reentered = !entry.equals(ENTRY) && !stepwise && segs.values().stream().anyMatch(b -> jumpsTo(b, entry));
		if (reentered) segments.add(new Segment(ENTRY, true, segs.get(entry)));
		for (Map.Entry<String, List<Code>> e : segs.entrySet())
			segments.add(new Segment(e.getKey(), !stepwise && !reentered && e.getKey().equals(entry), e.getValue()));

		List<AtPre> atPres = new ArrayList<>();
		for (Clause cl : clauses)
			for (int t = cl.from(); t <= cl.to(); t++)
				if (toks.get(t).is("@") && toks.get(t + 1).is("pre")) {
					if (cl.pre()) throw refuse(c, op, "a precondition reads @pre");
					int st = chainStart(t - 1, c, op);
					String key = text.substring(toks.get(st).start(), toks.get(t - 1).end());
					if (atPres.stream().noneMatch(a -> a.key().equals(key)))
						atPres.add(new AtPre("pre_" + (atPres.size() + 1), key, st, t - 1));
				}

		List<Field> fields = new ArrayList<>(proc ? List.of(new Field("pc", "String")) : List.of(new Field("pc", "String"), new Field("target", c.name())));
		for (VarDecl d : op.paramList()) fields.add(new Field(d.name(), d.type().toString()));
		for (VarDecl d : locals) fields.add(new Field(d.name(), d.type().toString()));
		if (op.hasResultType()) fields.add(new Field("result", op.resultType().toString()));
		for (AtPre a : atPres) fields.add(new Field(a.field(), typeOf(model, c, op, a.key())));
		List<String> names = new ArrayList<>();
		for (Field f : fields) {
			if (names.contains(f.name())) throw refuse(c, op, "the name " + f.name() + " is used twice among pc, target, the parameters, the locals and the @pre fields");
			names.add(f.name());
			if (proc && c.attribute(f.name(), true) != null) throw refuse(c, op, "the class already has an attribute " + f.name() + ", which the process's pc or a local would become");
		}
		String call = proc ? c.name() : c.name() + Character.toUpperCase(op.name().charAt(0)) + op.name().substring(1) + "Call";
		return new Labelled(c, op, proc, reuse, call, fields, segments, clauses, atPres, from,
				clauses.isEmpty() ? end : clauses.get(clauses.size() - 1).to(), cls[1]);
	}

	/** How many awaits, whiles and statements after an if the body read so far has named. */
	private int[] named;
	/** The labels name() made, which the body does not carry: no step boundary of the call. */
	private final Set<String> invented = new HashSet<>();

	/**
	 * The statements l with a label on each place an await needs one, as PlusCal would: each
	 * unlabelled await, each unlabelled while that holds an await, and each unlabelled statement
	 * after an if that holds an await. The names are numbered in text order.
	 */
	private List<Node> name(List<Node> l) {
		List<Node> out = new ArrayList<>();
		for (int i = 0; i < l.size(); i++) {
			Node n = l.get(i);
			if (i > 0 && l.get(i - 1) instanceof If f && awaits(f) > 0 && !(n instanceof Lab) && !(n instanceof While && awaits(n) > 0))
				n = invented(new Lab("After" + ++named[2], name(n), n.from(), n.to()));
			else n = name(n);
			out.add(n);
		}
		return out;
	}

	private Node name(Node n) {
		if (n instanceof Lab l) {
			if (l.stmt() instanceof Await) named[0]++;
			Node s = l.stmt() instanceof Await ? l.stmt() : l.stmt() instanceof While w ? body(w) : name(l.stmt());
			return new Lab(l.name(), s, l.from(), l.to());
		}
		if (n instanceof Await a) return invented(new Lab("Await" + ++named[0], a, a.from(), a.to()));
		if (n instanceof If f) return new If(f.cFrom(), f.cTo(), name(f.then()), name(f.els()), f.from(), f.to());
		if (n instanceof While w) return awaits(w) > 0 ? invented(new Lab("While" + ++named[1], body(w), w.from(), w.to())) : body(w);
		return n;
	}

	private Lab invented(Lab l) {
		invented.add(l.name());
		return l;
	}

	/**
	 * The code with each jump to an invented label run in the same step: the label's code, under
	 * a branch on c for an await c, whose else branch stops the call at the await. path holds the
	 * invented labels this step already runs; a jump back to one is a loop inside the step.
	 */
	private List<Code> runThrough(List<Code> code, Map<String, List<Code>> segs, Set<String> path, MClass c, MOperation op) {
		List<Code> out = new ArrayList<>();
		for (Code x : code) {
			if (x instanceof Branch b) out.add(new Branch(b.cFrom(), b.cTo(), runThrough(b.then(), segs, path, c, op), runThrough(b.els(), segs, path, c, op)));
			else if (x instanceof Jump j && invented.contains(j.label())) {
				if (path.contains(j.label()))
					throw refuse(c, op, "a while that holds an await must carry a label: a call runs through an await that holds, so the loop at "
							+ j.label() + " would run inside one step, which is not translated");
				Set<String> p = new HashSet<>(path);
				p.add(j.label());
				List<Code> t = segs.get(j.label());
				if (!t.isEmpty() && t.get(0) instanceof Guard g) out.add(new Branch(g.cFrom(), g.cTo(), runThrough(t.subList(1, t.size()), segs, p, c, op), List.of(j)));
				else out.addAll(runThrough(t, segs, p, c, op));
			} else out.add(x);
		}
		return out;
	}

	private While body(While w) {
		return new While(w.cFrom(), w.cTo(), name(w.body()), w.from(), w.to());
	}

	/**
	 * Rule 4: the code of the statements l followed by a jump to k. A labelled statement starts a
	 * segment of its own, which segs receives in text order, and the code jumps to it.
	 */
	private List<Code> segments(List<Node> l, String k, Map<String, List<Code>> segs, MClass c, MOperation op) {
		if (l.isEmpty()) return List.of(new Jump(k));
		Node h = l.get(0);
		List<Node> rest = l.subList(1, l.size());
		if (h instanceof Lab lb) {
			if (lb.name().equals(DONE) || segs.containsKey(lb.name())) throw refuse(c, op, "the label " + lb.name() + " is reserved or used twice");
			segs.put(lb.name(), null);
			List<Code> code;
			if (lb.stmt() instanceof Await a)
				code = guarded(a, segments(rest, k, segs, c, op));
			else if (lb.stmt() instanceof While w)
				code = List.of(new Branch(w.cFrom(), w.cTo(), segments(w.body(), lb.name(), segs, c, op), segments(rest, k, segs, c, op)));
			else {
				List<Node> s = new ArrayList<>(List.of(lb.stmt()));
				s.addAll(rest);
				code = segments(s, k, segs, c, op);
			}
			segs.put(lb.name(), code);
			return List.of(new Jump(lb.name()));
		}
		if (h instanceof Goto g) {
			segments(rest, k, segs, c, op); // the segments of the labels after it; the statements before the next label never run
			return List.of(new Jump(g.label()));
		}
		if (h instanceof While && jumps(h) != null) throw refuse(c, op, "a while whose body holds a " + jumps(h) + " must carry a label itself");
		if (h instanceof If f && jumps(f) != null) {
			if (!rest.isEmpty() && !(rest.get(0) instanceof Lab))
				throw refuse(c, op, "a statement after an if whose branches hold a " + jumps(f) + " must carry a label");
			String next = rest.isEmpty() ? k : ((Lab) rest.get(0)).name();
			Code b = new Branch(f.cFrom(), f.cTo(), segments(f.then(), next, segs, c, op), segments(f.els(), next, segs, c, op));
			segments(rest, k, segs, c, op); // its segments; its code is the jump to next that both branches end with
			return List.of(b);
		}
		List<Code> out = new ArrayList<>(List.of(new Text(h.from(), h.to())));
		out.addAll(segments(rest, k, segs, c, op));
		return out;
	}

	private static List<Code> guarded(Await a, List<Code> code) {
		List<Code> l = new ArrayList<>(List.of(new Guard(a.cFrom(), a.cTo())));
		l.addAll(code);
		return l;
	}

	/** The statements of a sequence from token i to a depth-0 end or else, whose index stop receives. */
	private List<Node> seq(int i, int[] stop) {
		List<Node> l = new ArrayList<>();
		while (!endsSeq(i)) {
			Node n = stmt(i);
			l.add(n);
			i = n.to() + 1;
			if (!toks.get(i).is(";")) break;
			i++;
		}
		stop[0] = i;
		return l;
	}

	private boolean endsStmt(int i) {
		return endsSeq(i) || toks.get(i).is(";");
	}

	private boolean endsSeq(int i) {
		return i >= toks.size() - 1 || toks.get(i).is("end") || toks.get(i).is("else");
	}

	private Node stmt(int i) {
		if (toks.get(i).is("label") && toks.get(i + 1).kind() == Kind.IDENT && toks.get(i + 2).is(":")) {
			Node s = stmt(i + 3);
			return new Lab(toks.get(i + 1).text(), s, i, s.to());
		}
		if (toks.get(i).is("goto") && toks.get(i + 1).kind() == Kind.IDENT && endsStmt(i + 2)) return new Goto(toks.get(i + 1).text(), i, i + 1);
		int[] stop = new int[1];
		if (toks.get(i).is("await") && !toks.get(i + 1).is(":=")) {
			Node p = stmt(i + 1);
			return new Await(p.from(), p.to(), i, p.to());
		}
		if (toks.get(i).is("if")) {
			int then = until(i + 1, "then");
			List<Node> a = seq(then + 1, stop);
			List<Node> b = List.of();
			if (toks.get(stop[0]).is("else")) b = seq(stop[0] + 1, stop);
			return new If(i + 1, then - 1, a, b, i, stop[0]);
		}
		if (toks.get(i).is("while")) {
			int d = until(i + 1, "do");
			List<Node> a = seq(d + 1, stop);
			return new While(i + 1, d - 1, a, i, stop[0]);
		}
		int j = i;
		int depth = 0;
		while (j < toks.size() - 1 && !(depth == 0 && (toks.get(j).is(";") || toks.get(j).is("end") || toks.get(j).is("else"))))
			depth += delta(j++);
		return new Plain(i, j - 1);
	}

	/** The index of the first depth-0 token w from i on. */
	private int until(int i, String w) {
		int depth = 0;
		while (!(depth == 0 && toks.get(i).is(w))) {
			if (i >= toks.size() - 1) throw new IllegalArgumentException("split: no " + w + " after offset " + toks.get(i).start());
			depth += delta(i++);
		}
		return i;
	}

	/** The first token of the property chain e that ends at token i, as in e@pre. */
	private int chainStart(int i, MClass c, MOperation op) {
		while (true) {
			if (toks.get(i).is(")")) {
				int depth = 0;
				do {
					if (toks.get(i).is(")")) depth++;
					else if (toks.get(i).is("(")) depth--;
					i--;
				} while (depth > 0);
			}
			if (toks.get(i).kind() != Kind.IDENT) throw refuse(c, op, "the expression before @pre at offset " + toks.get(i).start() + " is not a property chain");
			if (!isAccess(toks.get(i - 1))) return i;
			i -= 2;
		}
	}

	/** The type of e in the context of op: self and the parameters. */
	private static String typeOf(MModel model, MClass c, MOperation op, String e) {
		Symtable st = new Symtable();
		try {
			st.add("self", c, null);
			for (VarDecl d : op.paramList()) st.add(d.name(), d.type(), null);
		} catch (SemanticException x) {
			throw refuse(c, op, x.getMessage());
		}
		StringWriter err = new StringWriter();
		Expression x = OCLCompiler.compileExpression(model, e, "@pre", new PrintWriter(err), st);
		if (x == null) throw refuse(c, op, "the expression " + e + " before @pre does not compile: " + err.toString().trim());
		return x.type().toString();
	}

	/** The token indices of the class header's name and of the class's closing end. */
	private int[] classSpan(MClass c) {
		for (int i = 0; i + 1 < toks.size(); i++)
			if ((toks.get(i).is("class") || toks.get(i).is("associationclass")) && toks.get(i + 1).is(c.name())) {
				int j = i + 2;
				int depth = 0;
				while (!(depth == 0 && toks.get(j).is("end"))) depth += delta(j++);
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

	/** The depth change at token j: delta of its text, plus one for an either or with statement, which end closes. */
	private int delta(int j) {
		return delta(toks.get(j)) + (choiceOpens(j) ? 1 : 0);
	}

	/** Whether token j starts USE's either statement (either at a statement start, not assigned or called) or its with (with x in). */
	private boolean choiceOpens(int j) {
		Tok t = toks.get(j);
		if (t.kind() != Kind.IDENT || j == 0 || j + 2 >= toks.size()) return false;
		if (t.is("with")) return toks.get(j + 1).kind() == Kind.IDENT && toks.get(j + 2).is("in");
		if (!t.is("either")) return false;
		Tok n = toks.get(j + 1);
		return Set.of("begin", ";", "then", "else", "do", "|", ":").contains(toks.get(j - 1).text()) && toks.get(j - 1).kind() != Kind.STRING
				&& !n.is(":=") && !isAccess(n);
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
			depth += delta(i);
			if (depth == 0) return i;
		}
		throw new IllegalArgumentException("split: unbalanced text after offset " + toks.get(open).start());
	}

	/** Whether token f no longer belongs to the expression of a pre- or postcondition. */
	private boolean endsClause(int f) {
		Tok t = toks.get(f);
		if (t.is("pre") && !toks.get(f - 1).is("@") || t.is("post") || t.is("end") || t.is("constraints") || t.is("statemachines")
				|| t.is("@") && !toks.get(f + 1).is("pre")) return true;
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
		for (Labelled q : procs.values()) {
			int start = lineStart(toks.get(q.from()).start());
			Tok kw = toks.get(q.from() - 1);
			boolean onlyOps = q.cls().operations().stream().allMatch(o -> procs.containsKey(o) || ops.stream().anyMatch(x -> x.op() == o));
			if (onlyOps && kw.is("operations") && indent(kw.start()) == kw.start() - lineStart(kw.start())) start = lineStart(kw.start());
			edits.add(new Edit(start, lineEnd(toks.get(q.to()).end()), ""));
		}
		for (Labelled l : ops) {
			if (l.process()) {
				StringBuilder po = new StringBuilder(segmentOps(l));
				// oclIsEnabled() type-checks only on a class with a process operation: keep an empty one, which no step runs.
				if (text.contains("oclIsEnabled")) po.append("\n  process ").append(l.op().name()).append("()\n  begin\n    label Stub: self.pc := self.pc\n  end\n");
				for (Labelled q : procsOf(l)) po.append(procedureOps(l, q));
				edits.add(new Edit(lineStart(toks.get(l.from()).start()), lineEnd(toks.get(l.to()).end()), po.toString()));
				int[] span = classSpan(l.cls());
				int at = -1;
				for (int i = span[0]; i < span[1] && at < 0; i++) if (toks.get(i).is("attributes")) at = lineEnd(toks.get(i).end());
				StringBuilder fs = new StringBuilder(at < 0 ? "attributes\n" : "");
				for (Field f : l.fields())
					fs.append("  ").append(f.name()).append(" : ").append(f.type())
							.append(f.name().equals("pc") ? " init: '" + l.segments().get(0).label() + "'" : "").append('\n');
				for (Labelled q : procsOf(l)) { // q's frame: its receiver, parameters and locals, one per process
					List<Field> frame = new ArrayList<>(List.of(new Field("self", q.cls().name())));
					frame.addAll(q.fields().subList(2, q.fields().size()));
					for (Field f : frame) {
						if (l.cls().attribute(prefix(q) + f.name(), true) != null) throw refuse(l.cls(), l.op(), "the class already has an attribute " + prefix(q) + f.name() + ", which a procedure's frame would become");
						fs.append("  ").append(prefix(q)).append(f.name()).append(" : ").append(f.type()).append('\n');
					}
				}
				if (!procsOf(l).isEmpty()) {
					if (l.cls().attribute("stack", true) != null) throw refuse(l.cls(), l.op(), "the class already has an attribute stack, which the process's stack of procedure calls would become");
					fs.append("  stack : Sequence(Tuple(pc : String, procedure : String)) init: Sequence{}\n");
				}
				for (int i = span[0]; i < span[1] && at < 0; i++) if (toks.get(i).is("operations")) at = lineStart(toks.get(i).start());
				edits.add(new Edit(at, at, fs.toString()));
				continue;
			}
			int start = lineStart(toks.get(l.from()).start());
			Tok kw = toks.get(l.from() - 1);
			boolean onlyOps = l.cls().operations().stream().allMatch(o -> procs.containsKey(o) || ops.stream().anyMatch(x -> x.op() == o));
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
		return b.append("operations\n").append(segmentOps(l)).append("end\n").toString();
	}

	/** The operations of l's segments, one per segment, guarded on pc. */
	private String segmentOps(Labelled l) {
		StringBuilder b = new StringBuilder();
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
				for (AtPre a : l.atPres()) body.add("self." + a.field() + " := " + rewrite(l, a.from(), a.to(), ren, "    "));
				if (l.reuse()) // a reused record starts with its locals undefined, as a fresh call does
					for (Field f : l.fields().subList(2 + l.op().paramList().size(), l.fields().size() - l.atPres().size()))
						body.add("self." + f.name() + " := null");
			}
			body.add(code(l, s.body(), ren, "    "));
			b.append("    ").append(String.join(";\n    ", body)).append("\n  end\n");
			if (s.entry()) {
				b.append("  pre fresh: self.pc.isUndefined()").append(l.reuse() ? " or self.pc = '" + DONE + "'" : "")
						.append("\n  pre target: target.isDefined()\n");
				for (Clause c : l.clauses())
					if (c.pre()) b.append("  pre").append(c.name() == null ? "" : " " + c.name()).append(": ")
							.append(rewrite(l, c.from(), c.to(), ren, "  ")).append('\n');
			} else b.append("  pre at").append(Character.toUpperCase(s.label().charAt(0))).append(s.label().substring(1))
					.append(": self.pc = '").append(s.label()).append("'\n");
			if (!s.body().isEmpty() && s.body().get(0) instanceof Guard g)
				b.append("  pre when").append(Character.toUpperCase(s.label().charAt(0))).append(s.label().substring(1))
						.append(": ").append(rewrite(l, g.cFrom(), g.cTo(), ren, "  ")).append('\n');
			if (s.exitsDone()) {
				Map<Integer, AtPre> atPre = new HashMap<>(); // each e@pre of the clauses, by the first token of e
				for (Clause c : l.clauses())
					for (int t = c.from(); t <= c.to(); t++)
						if (toks.get(t).is("@") && toks.get(t + 1).is("pre")) {
							int st = chainStart(t - 1, l.cls(), l.op());
							String key = text.substring(toks.get(st).start(), toks.get(t - 1).end());
							atPre.put(st, l.atPres().stream().filter(a -> a.key().equals(key)).findFirst().orElseThrow());
						}
				for (Clause c : l.clauses())
					if (!c.pre()) b.append("  post").append(c.name() == null ? "" : " " + c.name()).append(": self.pc = '" + DONE + "' implies (")
							.append(rewrite(l, c.from(), c.to(), renames(l, false), "  ", atPre)).append(")\n");
			}
		}
		return b.toString();
	}

	/**
	 * The names a segment replaces. The entry step has the operation's parameters and the receiver
	 * as its own parameters, so there only the locals move to the record.
	 */
	private static Map<String, String> renames(Labelled l, boolean entry) {
		Map<String, String> m = new LinkedHashMap<>();
		if (!l.process()) m.put("self", entry ? "target" : "self.target");
		for (Field f : l.fields().subList(l.process() ? 1 : 2, l.fields().size())) m.put(f.name(), "self." + f.name());
		if (entry) for (VarDecl d : l.op().paramList()) m.remove(d.name());
		return m;
	}

	/**
	 * The operations of process l that run procedure q's segments: one per label, guarded on the
	 * process's pc, with q's receiver, parameters and locals read from q's frame in the process.
	 */
	private String procedureOps(Labelled l, Labelled q) {
		Map<String, String> ren = new LinkedHashMap<>();
		ren.put("self", "self." + prefix(q) + "self");
		for (Field f : q.fields().subList(2, q.fields().size())) ren.put(f.name(), "self." + prefix(q) + f.name());
		StringBuilder b = new StringBuilder();
		for (Segment s : q.segments()) {
			String cap = Character.toUpperCase(s.label().charAt(0)) + s.label().substring(1);
			b.append("\n  ").append(procOpName(l, q, s)).append("()\n  begin\n    ").append(code(q, s.body(), ren, "    "))
					.append("\n  end\n  pre at").append(cap).append(": self.pc = '").append(s.label()).append("'\n");
			if (s.body().size() > 0 && s.body().get(0) instanceof Guard g)
				b.append("  pre when").append(cap).append(": ").append(rewrite(q, g.cFrom(), g.cTo(), ren, "  ")).append('\n');
		}
		return b.toString();
	}

	/**
	 * PlusCal's call: the procedure's frame gets the receiver and the arguments, its locals start
	 * undefined, a record with the return label ret and the procedure goes on top of the stack, and
	 * pc moves to the procedure's first label. A call at the end of a procedure's body is refused.
	 */
	private String call(Labelled l, Labelled q, Text t, String ret, Map<String, String> ren, String ind) {
		if (ret.equals(DONE) && procs.containsKey(l.op()))
			throw refuse(l.cls(), l.op(), "the procedure call `" + text.substring(toks.get(t.from()).start(), toks.get(t.to()).end()) + "' ends the procedure's body (a tail call), which is not translated");
		int o = t.from() + 2;
		while (!(toks.get(o).is("(") && close(o) == t.to())) o++;
		String r = rewrite(l, t.from(), o - 3, ren, ind); // an undefined receiver fails the step, as USE fails the call
		List<String> s = new ArrayList<>(List.of("(if (" + r + ").isDefined() then self else null endif)." + prefix(q) + "self := " + r));
		List<VarDecl> ps = new ArrayList<>();
		for (VarDecl d : q.op().paramList()) ps.add(d);
		int a = o + 1;
		for (int i = 0; i < ps.size(); i++) {
			int e = a, depth = 0;
			while (!(depth == 0 && (toks.get(e).is(",") || e == t.to()))) depth += delta(e++);
			s.add("self." + prefix(q) + ps.get(i).name() + " := " + rewrite(l, a, e - 1, ren, ind));
			a = e + 1;
		}
		for (Field f : q.fields().subList(2 + ps.size(), q.fields().size())) s.add("self." + prefix(q) + f.name() + " := null");
		s.add("self.stack := self.stack->prepend(Tuple{pc = '" + ret + "', procedure = '" + q.cls().name() + "::" + q.op().name() + "'})");
		s.add("self.pc := '" + q.segments().get(0).label() + "'");
		return String.join(";\n" + ind, s);
	}

	/** The code of a segment, its statements separated by ;, its later lines indented to ind. */
	private String code(Labelled l, List<Code> code, Map<String, String> ren, String ind) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < code.size(); i++) {
			Code c = code.get(i);
			Labelled q = c instanceof Text t ? procCall(t.from(), t.to()) : null;
			if (q != null && i + 1 < code.size() && code.get(i + 1) instanceof Jump j) {
				out.add(call(l, q, (Text) c, j.label(), ren, ind));
				i++;
			} else if (q != null) throw refuse(l.cls(), l.op(), "a procedure call that no step end follows is not translated");
			else if (c instanceof Jump j && j.label().equals(DONE) && procs.containsKey(l.op())) // PlusCal's return
				out.add("self.pc := self.stack->first().pc;\n" + ind + "self.stack := self.stack->excluding(self.stack->first())");
			else if (c instanceof Text t) out.add(rewrite(l, t.from(), t.to(), ren, ind));
			else if (c instanceof Jump j) out.add("self.pc := '" + j.label() + "'");
			else if (c instanceof Guard) continue; // a precondition of the segment
			else if (c instanceof Branch b) {
				String in = ind + "  ";
				out.add("if " + rewrite(l, b.cFrom(), b.cTo(), ren, ind) + " then\n" + in + code(l, b.then(), ren, in) + "\n" + ind + "else\n"
						+ in + code(l, b.els(), ren, in) + "\n" + ind + "end");
			}
		}
		return String.join(";\n" + ind, out);
	}

	private String rewrite(Labelled l, int from, int to, Map<String, String> ren, String ind) {
		return rewrite(l, from, to, ren, ind, Map.of());
	}

	/**
	 * The source text of tokens from..to with the names replaced and each e@pre, keyed by the
	 * first token of e, replaced by its field. Its later lines are re-indented to ind.
	 */
	private String rewrite(Labelled l, int from, int to, Map<String, String> ren, String ind, Map<Integer, AtPre> atPre) {
		StringBuilder b = new StringBuilder();
		Set<String> params = Set.copyOf(l.op().paramNames());
		for (int i = from; i <= to; i++) {
			Tok t = toks.get(i);
			if (i > from) b.append(text, toks.get(i - 1).end(), t.start());
			AtPre a = atPre.get(i);
			if (a != null) {
				b.append("self.").append(a.field());
				i += a.to() - a.from() + 2; // past e, @ and pre; a is the first occurrence, with as many tokens as this one
				continue;
			}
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

	private Settings settings(Settings in, List<Labelled> ops) {
		Settings out = Settings.parse(in.text().lines().toList(), "settings");
		out.steps.clear();
		for (Settings.Step st : in.steps) {
			Labelled l = find(ops, st.cls, st.op);
			if (procs.keySet().stream().anyMatch(o -> o.cls().name().equals(st.cls) && o.name().equals(st.op)))
				throw new IllegalArgumentException("split: " + st + " names the procedure " + st.cls + "::" + st.op + ", which runs in the steps of the processes that call it");
			if (st.kind.startsWith("new") && ops.stream().anyMatch(x -> x.process() && x.cls().name().equals(st.cls)))
				throw new IllegalArgumentException("split: " + st + " creates a process after Init; a PlusCal process set is fixed at Init (use4llm#35)");
			if (l != null && l.process()) throw new IllegalArgumentException("split: " + st + " names the process operation " + st.cls + "::" + st.op + ", whose steps need no settings line");
			if (!st.kind.equals("calls")) {
				if (l != null) throw new IllegalArgumentException("split: " + st + " names a labelled operation; use calls=\"N\" in its @tla annotation, or calls " + st.cls + "::" + st.op
						+ " N in the settings");
				out.steps.add(st);
				continue;
			}
			if (l == null) throw new IllegalArgumentException("split: " + st + " names no operation with a SOIL body");
			out.objects.put(l.callClass(), st.count);
			out.domains.putIfAbsent(l.cls().name(), new ArrayList<>(List.of("objects")));
			for (Segment s : l.segments()) {
				if (s.entry()) out.steps.add(new Settings.Step("new-call", l.callClass(), l.opName(s)));
				if (!s.entry() || l.reuse()) out.steps.add(new Settings.Step("call", l.callClass(), l.opName(s)));
			}
		}
		for (Labelled l : ops) {
			String q = l.cls().name() + "::" + l.op().name();
			if (l.process()) {
				for (Segment s : l.segments()) out.steps.add(new Settings.Step("call", l.callClass(), l.opName(s)));
				for (Labelled pq : procsOf(l))
					for (Segment s : pq.segments()) out.steps.add(new Settings.Step("call", l.callClass(), procOpName(l, pq, s)));
				continue;
			}
			if (in.steps.stream().noneMatch(st -> st.kind.equals("calls") && q.equals(st.cls + "::" + st.op)))
				throw new IllegalArgumentException("split: " + q + " holds a label or an await but no settings line calls " + q + " N");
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
