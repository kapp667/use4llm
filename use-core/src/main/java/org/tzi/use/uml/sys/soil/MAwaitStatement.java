package org.tzi.use.uml.sys.soil;

import java.util.List;

import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.value.BooleanValue;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

/**
 * The SOIL statement {@code await cond}, allowed only in the top-level
 * sequence of an operation body. When the condition is false, the call stops
 * there: {@link MObjectOperationCallStatement} hands it to the system as a
 * blocked call, and the shell command {@code resume N} runs it on from the
 * next top-level statement once the condition holds.
 */
public class MAwaitStatement extends MStatement {

	/** The signal a false await sends up to the operation call that runs the body. */
	public static final class Blocked extends RuntimeException {
		private static final long serialVersionUID = 1L;
		private final MAwaitStatement fAwait;
		Blocked(MAwaitStatement await) {
			super(null, null, false, false);
			fAwait = await;
		}
		public MAwaitStatement getAwait() {
			return fAwait;
		}
	}

	private final Expression fCondition;

	public MAwaitStatement(Expression condition) {
		fCondition = condition;
	}

	public Expression getCondition() {
		return fCondition;
	}

	/** @return whether the condition holds; an undefined condition is an error */
	public boolean holds(SoilEvaluationContext context) throws EvaluationFailedException {
		Value value = EvalUtil.evaluateExpression(context, fCondition, false);
		if (!value.isDefined()) {
			throw new EvaluationFailedException("Await condition " + StringUtil.inQuotes(fCondition) + " is undefined.");
		}
		return ((BooleanValue) value).isTrue();
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		if (!holds(context)) {
			throw new Blocked(this);
		}
		return null;
	}

	/** The top-level statements of an operation body; a blocked call's program counter indexes them. */
	public static List<MStatement> topLevel(MStatement body) {
		if (body instanceof MBlockStatement b) {
			body = b.getBody();
		}
		if (body instanceof MSequenceStatement s) {
			return s.getStatements();
		}
		return List.of(body);
	}

	/** @return the index of the top-level statement of body that is or labels this await, or -1 */
	public int indexIn(MStatement body) {
		List<MStatement> top = topLevel(body);
		for (int i = 0; i < top.size(); ++i) {
			MStatement s = top.get(i);
			while (s instanceof MLabelledStatement l) {
				s = l.getStatement();
			}
			if (s == this) {
				return i;
			}
		}
		return -1;
	}

	/** Runs an operation body from its top-level statement {@code from}, following gotos. */
	public static void runBody(MStatement body, int from, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		if (from == 0) {
			MGotoStatement.runBody(body, context, result);
			return;
		}
		List<MStatement> top = topLevel(body);
		try {
			for (int i = from; i < top.size(); ++i) {
				top.get(i).execute(context, result);
			}
		} catch (MGotoStatement.Jump j) {
			MGotoStatement.runBody(body, j.getLabel(), context, result);
		}
	}

	@Override
	protected String shellCommand() {
		return "await " + fCondition;
	}

	@Override
	public String toString() {
		return shellCommand();
	}

	@Override
	public void processWithVisitor(MStatementVisitor v) throws Exception {
		v.visit(this);
	}

	/** The shell command {@code resume N}: runs blocked call N on, as one undoable-on-failure step. */
	public static final class Resume extends MStatement {
		private final int fId;

		public Resume(int id) {
			fId = id;
		}

		@Override
		public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
				throws EvaluationFailedException {
			context.getSystem().runBlockedCall(fId, context, result);
			return null;
		}

		@Override
		protected String shellCommand() {
			return "resume " + fId;
		}

		@Override
		public String toString() {
			return shellCommand();
		}

		@Override
		public void processWithVisitor(MStatementVisitor v) {
		}
	}
}
