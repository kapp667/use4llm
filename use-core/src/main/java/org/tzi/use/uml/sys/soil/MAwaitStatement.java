package org.tzi.use.uml.sys.soil;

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

	private static final java.util.concurrent.atomic.AtomicInteger KEYS = new java.util.concurrent.atomic.AtomicInteger();

	/** Not an identifier, so no label of the body can have it. */
	private final String fKey = "#await" + KEYS.incrementAndGet();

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
			if (context.getSystem().inBranch()) {
				throw new EvaluationFailedException("Await " + StringUtil.inQuotes(fCondition)
						+ " is false: the chosen branch is disabled.");
			}
			throw new Blocked(this);
		}
		return null;
	}

	/** @return the label-like key under which {@link #resume} runs a body on from just after this await */
	public String resumeKey() {
		return fKey;
	}

	/** Runs nothing and reports a match when label is this await's key: the enclosing statements then run on after it. */
	@Override
	public boolean resume(String label, SoilEvaluationContext context, StatementEvaluationResult result) {
		return fKey.equals(label);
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
