package org.tzi.use.uml.sys.soil;

import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MObject;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

/**
 * The shell command {@code step p}: runs one step of process {@code p}, an
 * object whose class has a process operation. A step runs from the process's
 * program counter to the next label, goto, false await or the end of the
 * body, as one PlusCal step.
 */
public final class MProcessStep extends MStatement {

	/** The signal a process step sends when it reaches a label: the step ends there. */
	public static final class Yield extends RuntimeException {
		private static final long serialVersionUID = 1L;
		private final String fLabel;
		Yield(String label) {
			super(null, null, false, false);
			fLabel = label;
		}
		public String getLabel() {
			return fLabel;
		}
	}

	/** @return whether the statement runs in a process step, so that a label ends the step */
	static boolean active(SoilEvaluationContext context) {
		return context.getSystem().inProcessStep();
	}

	static void yieldAt(String label) {
		throw new Yield(label);
	}

	private final String fObjectName;

	public MProcessStep(String objectName) {
		fObjectName = objectName;
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		MObject self = context.getSystem().state().objectByName(fObjectName);
		if (self == null) {
			throw new EvaluationFailedException("No object " + StringUtil.inQuotes(fObjectName) + ".");
		}
		context.getSystem().runProcessStep(self, this, context, result);
		return null;
	}

	@Override
	protected String shellCommand() {
		return "step " + fObjectName;
	}

	@Override
	public String toString() {
		return shellCommand();
	}

	@Override
	public void processWithVisitor(MStatementVisitor v) {
	}

	/** @return the label of the first statement of a process body, or null */
	public static String firstLabel(MStatement body) {
		while (true) {
			if (body instanceof MBlockStatement) {
				body = ((MBlockStatement) body).getBody();
			} else if (body instanceof MSequenceStatement && ((MSequenceStatement) body).getNumStatements() > 0) {
				body = ((MSequenceStatement) body).getStatements().get(0);
			} else if (body instanceof MLabelledStatement) {
				return ((MLabelledStatement) body).getName();
			} else {
				return null;
			}
		}
	}

	/**
	 * Checks PlusCal's labelling rules on a process body: the first statement
	 * is labelled, every while is labelled, the statement after an if that
	 * holds a label or a goto is labelled, and no for loop holds a label.
	 *
	 * @return the first broken rule, or null
	 */
	public static String checkBody(MStatement body) {
		if (firstLabel(body) == null) {
			return "the body of a process operation must start with a label";
		}
		return check(body, false);
	}

	private static String check(MStatement s, boolean labelled) {
		if (s instanceof MLabelledStatement) {
			return check(((MLabelledStatement) s).getStatement(), true);
		}
		if (s instanceof MWhileStatement) {
			if (!labelled) {
				return "a while loop in a process body must be labelled";
			}
			return check(((MWhileStatement) s).getBody(), false);
		}
		if (s instanceof MIterationStatement) {
			if (holdsLabel(((MIterationStatement) s).getBody())) {
				return "a for loop in a process body cannot hold a label or a goto; use a while loop";
			}
			return null;
		}
		if (s instanceof MBlockStatement) {
			return check(((MBlockStatement) s).getBody(), false);
		}
		if (s instanceof MConditionalExecutionStatement) {
			MConditionalExecutionStatement c = (MConditionalExecutionStatement) s;
			String error = check(c.getThenStatement(), false);
			return error != null ? error : check(c.getElseStatement(), false);
		}
		if (s instanceof MSequenceStatement) {
			java.util.List<MStatement> statements = ((MSequenceStatement) s).getStatements();
			for (int i = 0; i < statements.size(); i++) {
				MStatement current = statements.get(i);
				String error = check(current, false);
				if (error != null) {
					return error;
				}
				MStatement inner = current instanceof MLabelledStatement ? ((MLabelledStatement) current).getStatement() : current;
				if (inner instanceof MConditionalExecutionStatement && holdsLabel(inner) && i + 1 < statements.size()
						&& !(statements.get(i + 1) instanceof MLabelledStatement)) {
					return "the statement after an if that holds a label or a goto must be labelled";
				}
			}
		}
		return null;
	}

	private static boolean holdsLabel(MStatement s) {
		if (s == null) {
			return false;
		}
		if (s instanceof MLabelledStatement || s instanceof MGotoStatement) {
			return true;
		}
		if (s instanceof MWhileStatement) {
			return holdsLabel(((MWhileStatement) s).getBody());
		}
		if (s instanceof MIterationStatement) {
			return holdsLabel(((MIterationStatement) s).getBody());
		}
		if (s instanceof MBlockStatement) {
			return holdsLabel(((MBlockStatement) s).getBody());
		}
		if (s instanceof MConditionalExecutionStatement) {
			MConditionalExecutionStatement c = (MConditionalExecutionStatement) s;
			return holdsLabel(c.getThenStatement()) || holdsLabel(c.getElseStatement());
		}
		if (s instanceof MSequenceStatement) {
			for (MStatement t : ((MSequenceStatement) s).getStatements()) {
				if (holdsLabel(t)) {
					return true;
				}
			}
		}
		return false;
	}
}
