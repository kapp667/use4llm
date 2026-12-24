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

	/** The choices of the step, in the order its either and with statements run; null if one is not a number */
	private final java.util.List<Integer> fChoices = new java.util.ArrayList<>();

	private final String fCommand;

	/** @param arg the process name, then one choice per either or with the step runs */
	public MProcessStep(String arg) {
		fCommand = "step " + arg.trim().replaceAll("\\s+", " ");
		String[] parts = arg.trim().split("\\s+");
		fObjectName = parts[0];
		for (int i = 1; i < parts.length; i++) {
			try {
				fChoices.add(Integer.parseInt(parts[i]));
			} catch (NumberFormatException e) {
				fChoices.add(null);
			}
		}
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		MObject self = context.getSystem().state().objectByName(fObjectName);
		if (self == null) {
			throw new EvaluationFailedException("No object " + StringUtil.inQuotes(fObjectName) + ".");
		}
		if (fChoices.contains(null)) {
			throw new EvaluationFailedException("A choice of step must be a number.");
		}
		context.getSystem().runProcessStep(self, this, fChoices, context, result);
		return null;
	}

	@Override
	protected String shellCommand() {
		return fCommand;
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
		return check(body, false, true);
	}

	/** @return whether a process step runs the operation as a PlusCal procedure: its body holds a label */
	public static boolean isProcedure(org.tzi.use.uml.mm.MOperation op) {
		return op.getStatement() != null && holdsLabel(op.getStatement());
	}

	/** Checks the labelling rules of {@link #checkBody} on a procedure body. @return the first broken rule, or null */
	public static String checkProcedureBody(MStatement body) {
		if (firstLabel(body) == null) {
			return "the body of a procedure must start with a label";
		}
		String error = check(body, false, true);
		return error == null ? null : error.replace("process body", "procedure body");
	}

	/**
	 * @param stepEndsAfter whether a step ends right after s: a label or a goto
	 *        follows, or the end of a while turn or of the body. A call records it,
	 *        because a call of a procedure must be followed by one (PlusCal rule 18).
	 */
	private static String check(MStatement s, boolean labelled, boolean stepEndsAfter) {
		if (s instanceof MObjectOperationCallStatement) {
			((MObjectOperationCallStatement) s).setStepEndsAfter(stepEndsAfter);
			return null;
		}
		if (s instanceof MLabelledStatement) {
			return check(((MLabelledStatement) s).getStatement(), true, stepEndsAfter);
		}
		if (s instanceof MWhileStatement) {
			if (!labelled) {
				return "a while loop in a process body must be labelled";
			}
			return check(((MWhileStatement) s).getBody(), false, true);
		}
		if (s instanceof MIterationStatement) {
			if (holdsLabel(((MIterationStatement) s).getBody())) {
				return "a for loop in a process body cannot hold a label or a goto; use a while loop";
			}
			return null;
		}
		if (s instanceof MBlockStatement) {
			return check(((MBlockStatement) s).getBody(), false, stepEndsAfter);
		}
		if (s instanceof MConditionalExecutionStatement) {
			MConditionalExecutionStatement c = (MConditionalExecutionStatement) s;
			String error = check(c.getThenStatement(), false, stepEndsAfter);
			return error != null ? error : check(c.getElseStatement(), false, stepEndsAfter);
		}
		if (s instanceof MSequenceStatement) {
			java.util.List<MStatement> statements = ((MSequenceStatement) s).getStatements();
			for (int i = 0; i < statements.size(); i++) {
				MStatement current = statements.get(i);
				boolean next = i + 1 < statements.size() ? statements.get(i + 1) instanceof MLabelledStatement
						|| statements.get(i + 1) instanceof MGotoStatement : stepEndsAfter;
				String error = check(current, false, next);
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
