package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.List;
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
import org.tzi.use.uml.sys.soil.MBlockStatement;
import org.tzi.use.uml.sys.soil.MConditionalExecutionStatement;
import org.tzi.use.uml.sys.soil.MEmptyStatement;
import org.tzi.use.uml.sys.soil.MIterationStatement;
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
		return new Ir.Body(List.of(new Ir.Step(new Ir.LabelRef(op.name()), Optional.empty(), stmts)));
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
