package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.ocl.expr.ExpConstString;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.sys.soil.MAssertStatement;
import org.tzi.use.uml.sys.soil.MAttributeAssignmentStatement;
import org.tzi.use.uml.sys.soil.MAwaitStatement;
import org.tzi.use.uml.sys.soil.MBlockStatement;
import org.tzi.use.uml.sys.soil.MConditionalExecutionStatement;
import org.tzi.use.uml.sys.soil.MEitherStatement;
import org.tzi.use.uml.sys.soil.MEmptyStatement;
import org.tzi.use.uml.sys.soil.MGotoStatement;
import org.tzi.use.uml.sys.soil.MIterationStatement;
import org.tzi.use.uml.sys.soil.MLabelledStatement;
import org.tzi.use.uml.sys.soil.MLibraryOperationCallStatement;
import org.tzi.use.uml.sys.soil.MLinkInsertionStatement;
import org.tzi.use.uml.sys.soil.MNewObjectStatement;
import org.tzi.use.uml.sys.soil.MRValue;
import org.tzi.use.uml.sys.soil.MRValueExpression;
import org.tzi.use.uml.sys.soil.MRValueNewObject;
import org.tzi.use.uml.sys.soil.MSequenceStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.uml.sys.soil.MVariableAssignmentStatement;
import org.tzi.use.uml.sys.soil.MWhileStatement;
import org.tzi.use.uml.sys.soil.MWithStatement;
import org.tzi.use.uml.sys.soil.MObjectOperationCallStatement;
import org.tzi.use.uml.sys.soil.MRValueOperationCall;
import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.tla.api.ClassRef;

/** Lowers the SOIL body of one operation into one step of statements. Each statement class has one row. */
final class BodyLowering {
	private final Refusals refusals;
	private final String element;
	private final ExprLowering exprs;

	private BodyLowering(Refusals refusals, String element) {
		this.refusals = refusals;
		this.element = element;
		this.exprs = new ExprLowering(refusals, element);
	}

	/** The body of the operation: one step labelled with the operation's name. */
	static Ir.Body lower(Refusals refusals, OpRef op, MStatement statement) {
		BodyLowering lowering = new BodyLowering(refusals, op.toString());
		List<Ir.Stmt> stmts = lowering.list(statement, true);
		return new Ir.Body(List.of(new Ir.Step(new Ir.LabelRef(op.name()), Optional.empty(), stmts)), locals(statement));
	}

	/** The variables that the body declares, undefined until a statement assigns them, and result, which USE declares. */
	private static List<Ir.LocalRef> locals(MStatement statement) {
		List<Ir.LocalRef> out = new ArrayList<>(List.of(new Ir.LocalRef("result")));
		if (statement instanceof MBlockStatement b) {
			b.getVariableDeclarations().forEach(v -> out.add(new Ir.LocalRef(v.name())));
		}
		return out;
	}

	/** An operation that no role lowers still refuses an either or a with in its body (2.17): no step numbers it. */
	static void refuseChoice(Refusals refusals, OpRef op, MStatement statement) {
		if (holdsChoice(statement)) {
			refusals.refuse(RefusalCode.CHOICE_OUTSIDE_PROCESS, op.toString(), "an either or a with outside a process step");
		}
	}

	private static boolean holdsChoice(MStatement s) {
		return switch (s) {
			case MEitherStatement e -> true;
			case MWithStatement w -> true;
			case MSequenceStatement seq -> seq.getStatements().stream().anyMatch(BodyLowering::holdsChoice);
			case MBlockStatement b -> holdsChoice(b.getBody());
			case MLabelledStatement l -> holdsChoice(l.getStatement());
			case MWhileStatement w -> holdsChoice(w.getBody());
			case MIterationStatement f -> holdsChoice(f.getBody());
			case MConditionalExecutionStatement c -> holdsChoice(c.getThenStatement()) || (c.getElseStatement() != null && holdsChoice(c.getElseStatement()));
			case null, default -> false;
		};
	}

	/** The label at which a call record ends. */
	static final Ir.LabelRef DONE = new Ir.LabelRef("Done");

	private final Map<String, Ir.Step> steps = new LinkedHashMap<>();
	/** A process step blocks at an await that opens it and never moves its program counter there. */
	private boolean process;
	private final IdentityHashMap<MAwaitStatement, String> awaits = new IdentityHashMap<>();

	/**
	 * The body of an operation run by call records, cut into steps. The first step, labelled with the operation's
	 * name, runs when the call starts. A label starts a step. An await that holds runs on in the same step; one that
	 * does not ends the step, and the step that the await opens goes on once it holds. Each step ends with a Goto.
	 */
	static Ir.Body lowerSteps(Refusals refusals, OpRef op, MStatement statement, Ir.LabelRef end) {
		BodyLowering lowering = new BodyLowering(refusals, op.toString());
		MStatement root = statement instanceof MBlockStatement b ? b.getBody() : statement;
		List<MStatement> nodes = flat(root);
		List<Ir.Stmt> first = lowering.cut(nodes, List.of(new Ir.Goto(end)));
		for (int i = 0; i < nodes.size(); i++) {
			if (nodes.get(i) instanceof MLabelledStatement l) {
				lowering.step(l, nodes.subList(i + 1, nodes.size()), List.of(new Ir.Goto(end)));
			}
		}
		List<Ir.Step> all = new ArrayList<>();
		all.add(new Ir.Step(new Ir.LabelRef(op.name()), Optional.empty(), first));
		all.addAll(lowering.steps.values());
		return new Ir.Body(all, locals(statement));
	}

	/**
	 * The body of a process operation, cut into steps as PlusCal cuts a process. A body that opens with a label starts
	 * there; otherwise the first step carries the operation's name. An await opens its step, or it is refused.
	 */
	static Ir.Body lowerProcess(Refusals refusals, OpRef op, MStatement statement) {
		BodyLowering lowering = new BodyLowering(refusals, op.toString());
		lowering.process = true;
		MStatement root = statement instanceof MBlockStatement b ? b.getBody() : statement;
		List<MStatement> nodes = flat(root);
		List<Ir.Stmt> end = List.of(new Ir.Goto(DONE));
		List<Ir.Step> all = new ArrayList<>();
		if (nodes.isEmpty() || !(nodes.get(0) instanceof MLabelledStatement)) {
			all.add(lowering.head(new Ir.LabelRef(op.name()), nodes, end));
		}
		for (int i = 0; i < nodes.size(); i++) {
			if (nodes.get(i) instanceof MLabelledStatement l) {
				lowering.step(l, nodes.subList(i + 1, nodes.size()), end);
			}
		}
		all.addAll(lowering.steps.values());
		return new Ir.Body(all, locals(statement));
	}

	/** A step whose statements start with these. In a process, an await at their head is the step's await. */
	private Ir.Step head(Ir.LabelRef label, List<MStatement> from, List<Ir.Stmt> cont) {
		if (process && !from.isEmpty() && from.get(0) instanceof MAwaitStatement a) {
			Optional<Ir.Expr> cond = exprs.lower(a.getCondition());
			return new Ir.Step(label, cond, cut(from.subList(1, from.size()), cont));
		}
		return new Ir.Step(label, Optional.empty(), cut(from, cont));
	}

	private static List<MStatement> flat(MStatement s) {
		List<MStatement> out = new ArrayList<>();
		if (s instanceof MSequenceStatement seq) {
			seq.getStatements().forEach(one -> out.addAll(flat(one)));
		} else if (s != null && !(s instanceof MEmptyStatement)) {
			out.add(s);
		}
		return out;
	}

	private static boolean holdsAwait(MStatement s) {
		return switch (s) {
			case MAwaitStatement a -> true;
			case MSequenceStatement seq -> seq.getStatements().stream().anyMatch(BodyLowering::holdsAwait);
			case MBlockStatement b -> holdsAwait(b.getBody());
			case MLabelledStatement l -> holdsAwait(l.getStatement());
			case MWhileStatement w -> holdsAwait(w.getBody());
			case MConditionalExecutionStatement c -> holdsAwait(c.getThenStatement()) || (c.getElseStatement() != null && holdsAwait(c.getElseStatement()));
			case null, default -> false;
		};
	}

	/** The statements of a step from these statements on, then cont, which ends with a Goto. */
	private List<Ir.Stmt> cut(List<MStatement> nodes, List<Ir.Stmt> cont) {
		List<Ir.Stmt> out = new ArrayList<>();
		for (int i = 0; i < nodes.size(); i++) {
			MStatement s = nodes.get(i);
			List<MStatement> after = nodes.subList(i + 1, nodes.size());
			switch (s) {
				case MGotoStatement g -> {
					out.add(new Ir.Goto(new Ir.LabelRef(g.getName())));
					return out;
				}
				case MLabelledStatement l -> {
					step(l, after, cont);
					out.add(new Ir.Goto(new Ir.LabelRef(l.getName())));
					return out;
				}
				case MAwaitStatement a when process -> {
					unsupported(RefusalCode.AWAIT_NOT_FIRST, "an await that does not open its step (an await of a process must be the first statement of its step)", s, out);
					return out;
				}
				case MAwaitStatement a -> {
					List<Ir.Stmt> rest = cut(after, cont);
					String label = awaits.computeIfAbsent(a, k -> "await_" + (awaits.size() + 1));
					Optional<Ir.Expr> cond = exprs.lower(a.getCondition());
					if (cond.isEmpty()) {
						return out;
					}
					steps.putIfAbsent(label, new Ir.Step(new Ir.LabelRef(label), cond, rest));
					out.add(new Ir.If(cond.get(), rest, List.of(new Ir.Goto(new Ir.LabelRef(label)))));
					return out;
				}
				case MConditionalExecutionStatement c -> {
					List<Ir.Stmt> rest = cut(after, cont);
					Optional<Ir.Expr> cond = exprs.lower(c.getCondition());
					List<Ir.Stmt> then = cut(flat(c.getThenStatement()), rest);
					List<Ir.Stmt> otherwise = cut(flat(c.getElseStatement()), rest);
					cond.ifPresent(e -> out.add(new Ir.If(e, then, otherwise)));
					return out;
				}
				case MWhileStatement w -> {
					boolean await = holdsAwait(w);
					unsupported(await ? RefusalCode.UNLABELLED_WHILE_AWAIT : RefusalCode.UNLABELLED_WHILE,
							await ? "a while that holds an await with no label (a while that holds an await must carry a label)"
									: "a while loop with no label", s, out);
					return out;
				}
				case MEitherStatement e when process -> {
					List<Ir.Stmt> rest = cut(after, cont);
					List<Ir.Branch> branches = new ArrayList<>();
					for (MStatement branch : e.getBranches()) {
						if (!inChoice(branch, "an either branch", out)) {
							return out;
						}
						List<MStatement> from = flat(branch);
						Optional<Ir.Expr> await = opening(from);
						branches.add(new Ir.Branch(await, cut(await.isPresent() ? from.subList(1, from.size()) : from, rest)));
					}
					out.add(new Ir.Either(branches));
					return out;
				}
				case MWithStatement w when process -> {
					if (!inChoice(w.getBody(), "a with body", out)) {
						return out;
					}
					List<Ir.Stmt> rest = cut(after, cont);
					Optional<Ir.Expr> range = exprs.lower(w.getRange());
					List<MStatement> from = flat(w.getBody());
					Optional<Ir.Expr> await = opening(from);
					List<Ir.Stmt> body = cut(await.isPresent() ? from.subList(1, from.size()) : from, rest);
					range.ifPresent(r -> out.add(new Ir.With(new Ir.LocalRef(w.getVarName()), r, await, body)));
					return out;
				}
				case MBlockStatement b -> {
					boolean await = holdsAwait(b);
					unsupported(await ? RefusalCode.AWAIT_IN_NESTED_BLOCK : RefusalCode.NESTED_BLOCK,
							await ? "an await inside a nested begin ... end block" : "a nested begin ... end block", s, out);
					return out;
				}
				case MObjectOperationCallStatement c when process -> {
					call(c, after, cont, out);
					return out;
				}
				default -> statement(s, false, out);
			}
		}
		out.addAll(cont);
		return out;
	}

	/**
	 * A call in a process step: a procedure call, then the Goto to its return point, which ends the step (1.12).
	 * Only an operation whose body holds a label is a procedure. A statement after the call in its step breaks
	 * PlusCal labelling rule 18 or 19 (2.11).
	 */
	private void call(MObjectOperationCallStatement c, List<MStatement> after, List<Ir.Stmt> cont, List<Ir.Stmt> out) {
		MOperation op = c.getOperation();
		OpRef callee = new OpRef(new ClassRef(op.cls().name()), op.name());
		if (!op.hasStatement() || !endsStep(op.getStatement())) {
			refusals.refuse(RefusalCode.UNKNOWN_STATEMENT, element, "a call of " + callee
					+ " in a process step (only an operation whose body holds a label is called, as a procedure)");
			return;
		}
		if (op.hasResultType()) {
			refuseResult(callee);
			return;
		}
		List<Ir.Stmt> rest = cut(after, cont);
		if (rest.size() != 1 || !(rest.get(0) instanceof Ir.Goto ret)) {
			refusals.refuse(RefusalCode.UNKNOWN_STATEMENT, element, "a statement after the call of " + callee
					+ " in the same step (the statement after a procedure call needs a label)");
			return;
		}
		Optional<Ir.Expr> receiver = exprs.lower(c.getObject());
		List<Ir.Expr> args = new ArrayList<>();
		for (org.tzi.use.uml.ocl.expr.Expression a : c.getArguments()) {
			exprs.lower(a).ifPresent(args::add);
		}
		if (receiver.isPresent() && args.size() == c.getArguments().length) {
			out.add(new Ir.ProcCall(callee, receiver.get(), args));
			out.add(ret);
		}
	}

	/** A labelled operation with a result type: a PlusCal procedure returns no value (2.9). */
	private void refuseResult(OpRef callee) {
		refusals.refuse(RefusalCode.PROCEDURE_RESULT, callee.toString(), "a labelled operation with a result type, " + callee
				+ " (a procedure returns no value)");
	}

	/** The condition of an await that opens these statements, or empty. */
	private Optional<Ir.Expr> opening(List<MStatement> from) {
		return !from.isEmpty() && from.get(0) instanceof MAwaitStatement a ? exprs.lower(a.getCondition()) : Optional.empty();
	}

	/**
	 * A step cannot end inside a choice: a label or a goto there is refused (PlusCal forbids it). So no label, goto
	 * or end of a turn follows a procedure call there, and USE fails such a call: it is refused too.
	 */
	private boolean inChoice(MStatement body, String where, List<Ir.Stmt> out) {
		if (endsStep(body)) {
			unsupported(RefusalCode.UNKNOWN_STATEMENT, "a label or a goto inside " + where + " (a step cannot end inside either or with)", body, out);
			return false;
		}
		if (callsProcedure(body)) {
			unsupported(RefusalCode.UNKNOWN_STATEMENT, "a procedure call inside " + where
					+ " (a procedure call needs a label, a goto or the end of a loop turn or body after it)", body, out);
			return false;
		}
		return true;
	}

	/** Whether s calls an operation whose body holds a label, which a process step runs as a procedure. */
	private static boolean callsProcedure(MStatement s) {
		return switch (s) {
			case MObjectOperationCallStatement c -> c.getOperation().hasStatement() && endsStep(c.getOperation().getStatement());
			case MSequenceStatement seq -> seq.getStatements().stream().anyMatch(BodyLowering::callsProcedure);
			case MBlockStatement b -> callsProcedure(b.getBody());
			case MWhileStatement w -> callsProcedure(w.getBody());
			case MConditionalExecutionStatement c -> callsProcedure(c.getThenStatement()) || (c.getElseStatement() != null && callsProcedure(c.getElseStatement()));
			case MEitherStatement e -> e.getBranches().stream().anyMatch(BodyLowering::callsProcedure);
			case MWithStatement w -> callsProcedure(w.getBody());
			case null, default -> false;
		};
	}

	private static boolean endsStep(MStatement s) {
		return switch (s) {
			case MLabelledStatement l -> true;
			case MGotoStatement g -> true;
			case MSequenceStatement seq -> seq.getStatements().stream().anyMatch(BodyLowering::endsStep);
			case MBlockStatement b -> endsStep(b.getBody());
			case MWhileStatement w -> endsStep(w.getBody());
			case MConditionalExecutionStatement c -> endsStep(c.getThenStatement()) || (c.getElseStatement() != null && endsStep(c.getElseStatement()));
			case MEitherStatement e -> e.getBranches().stream().anyMatch(BodyLowering::endsStep);
			case MWithStatement w -> endsStep(w.getBody());
			case null, default -> false;
		};
	}

	/** The step that the label opens. A labelled while is the step's loop: its body goes back to the label. */
	private void step(MLabelledStatement l, List<MStatement> after, List<Ir.Stmt> cont) {
		String name = l.getName();
		if (steps.containsKey(name)) {
			return;
		}
		steps.put(name, new Ir.Step(new Ir.LabelRef(name), Optional.empty(), List.of()));
		List<Ir.Stmt> stmts;
		if (l.getStatement() instanceof MWhileStatement w) {
			List<Ir.Stmt> exit = cut(after, cont);
			List<Ir.Stmt> body = cut(flat(w.getBody()), List.of(new Ir.Goto(new Ir.LabelRef(name))));
			Optional<Ir.Expr> cond = exprs.lower(w.getCondition());
			stmts = cond.isPresent() ? List.of(new Ir.If(cond.get(), body, exit)) : List.of();
		} else {
			List<MStatement> from = new ArrayList<>(flat(l.getStatement()));
			from.addAll(after);
			steps.put(name, head(new Ir.LabelRef(name), from, cont));
			return;
		}
		steps.put(name, new Ir.Step(new Ir.LabelRef(name), Optional.empty(), stmts));
	}

	private List<Ir.Stmt> list(MStatement s, boolean top) {
		List<Ir.Stmt> out = new ArrayList<>();
		statement(s, top, out);
		if (out.isEmpty()) {
			out.add(new Ir.Skip());
		}
		return out;
	}

	private void statement(MStatement s, boolean top, List<Ir.Stmt> out) {
		switch (s) {
			case null -> {
			}
			case MSequenceStatement seq -> {
				for (MStatement one : seq.getStatements()) {
					statement(one, top, out);
				}
			}
			case MEmptyStatement empty -> {
			}
			case MBlockStatement block -> {
				if (top) {
					statement(block.getBody(), top, out);
				} else {
					unsupported(RefusalCode.NESTED_BLOCK, "a nested begin ... end block", s, out);
				}
			}
			case MAttributeAssignmentStatement a -> attributeAssignment(a, out);
			case MVariableAssignmentStatement v -> variableAssignment(v, out);
			case MConditionalExecutionStatement c -> conditional(c, out);
			case MAssertStatement a -> assertion(a, out);
			case MLinkInsertionStatement l -> linkInsertion(l, out);
			case MLibraryOperationCallStatement l -> unsupported(RefusalCode.OUTPUT_STATEMENT, "an input or output statement", s, out);
			case MWhileStatement w -> unsupported(RefusalCode.UNLABELLED_WHILE, "a while loop with no label", s, out);
			case MIterationStatement f -> unsupported(RefusalCode.FOR_LOOP, "a for loop", s, out);
			case MEitherStatement e -> unsupported(RefusalCode.CHOICE_OUTSIDE_PROCESS, "an either outside a process step", s, out);
			case MWithStatement w -> unsupported(RefusalCode.CHOICE_OUTSIDE_PROCESS, "a with outside a process step", s, out);
			default -> unknown(s);
		}
	}

	private void unknown(MStatement s) {
		refusals.refuse(RefusalCode.UNKNOWN_STATEMENT, element, "statement " + s.getClass().getSimpleName());
	}

	/** A code in the disabled set sends the statement to the default row, except output, which does nothing. */
	private void unsupported(RefusalCode code, String text, MStatement s, List<Ir.Stmt> out) {
		if (!refusals.isDisabled(code)) {
			refusals.refuse(code, element, text);
		} else if (code == RefusalCode.OUTPUT_STATEMENT) {
			out.add(new Ir.Skip());
		} else {
			unknown(s);
		}
	}

	private void attributeAssignment(MAttributeAssignmentStatement a, List<Ir.Stmt> out) {
		MAttribute attr = a.getAttribute();
		Optional<Ir.Expr> receiver = exprs.lower(a.getObject());
		Optional<Ir.Expr> value = value(a.getRValue());
		if (receiver.isPresent() && value.isPresent()) {
			out.add(new Ir.AssignAttr(receiver.get(), new Ir.AttrRef(new ClassRef(attr.owner().name()), attr.name()), value.get()));
		}
	}

	private Optional<Ir.Expr> value(MRValue r) {
		if (r instanceof MRValueExpression e) {
			return exprs.lower(e.getExpression());
		}
		if (r instanceof MRValueOperationCall v && v.getOperationCallStatement() instanceof MObjectOperationCallStatement c
				&& c.getOperation().hasStatement() && endsStep(c.getOperation().getStatement())) {
			refuseResult(new OpRef(new ClassRef(c.getOperation().cls().name()), c.getOperation().name()));
			return Optional.empty();
		}
		refusals.refuse(RefusalCode.UNKNOWN_STATEMENT, element, "statement value " + r.getClass().getSimpleName());
		return Optional.empty();
	}

	private void variableAssignment(MVariableAssignmentStatement v, List<Ir.Stmt> out) {
		MRValue r = v.getValue();
		if (r instanceof MRValueNewObject n) {
			MNewObjectStatement created = n.getNewObjectStatement();
			out.add(new Ir.Create(new Ir.LocalRef(v.getVariableName()), new ClassRef(created.getObjectClass().name())));
			return;
		}
		value(r).ifPresent(e -> out.add(new Ir.AssignLocal(new Ir.LocalRef(v.getVariableName()), e)));
	}

	private void conditional(MConditionalExecutionStatement c, List<Ir.Stmt> out) {
		Optional<Ir.Expr> cond = exprs.lower(c.getCondition());
		List<Ir.Stmt> then = list(c.getThenStatement(), false);
		List<Ir.Stmt> otherwise = list(c.getElseStatement(), false);
		cond.ifPresent(e -> out.add(new Ir.If(e, then, otherwise)));
	}

	private void assertion(MAssertStatement a, List<Ir.Stmt> out) {
		Expression cond = a.getCondition();
		Expression message = a.getMessage();
		String text = message instanceof ExpConstString s ? s.value() : String.valueOf(cond);
		exprs.lower(cond).ifPresent(e -> out.add(new Ir.Assert(e, text)));
	}

	private void linkInsertion(MLinkInsertionStatement l, List<Ir.Stmt> out) {
		List<MRValue> ends = l.getParticipants();
		boolean plain = ends.size() == 2 && l.getLinkObjectName() == null
				&& l.getQualifiers().stream().allMatch(List::isEmpty);
		if (!plain) {
			unknown(l);
			return;
		}
		Optional<Ir.Expr> first = value(ends.get(0));
		Optional<Ir.Expr> second = value(ends.get(1));
		if (first.isPresent() && second.isPresent()) {
			out.add(new Ir.LinkInsert(l.getAssociation().name(), first.get(), second.get()));
		}
	}
}
