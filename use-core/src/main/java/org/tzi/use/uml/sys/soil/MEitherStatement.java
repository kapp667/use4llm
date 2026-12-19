package org.tzi.use.uml.sys.soil;

import java.util.ArrayList;
import java.util.List;

import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

/**
 * The statement {@code either S1 | S2 | ... end}, PlusCal's either. It runs
 * only in a process step, which names the branch to run with a choice.
 */
public class MEitherStatement extends MStatement {

	private final List<MStatement> fBranches;

	public MEitherStatement(List<MStatement> branches) {
		fBranches = branches;
	}

	public List<MStatement> getBranches() {
		return fBranches;
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		List<String> options = new ArrayList<>();
		for (MStatement branch : fBranches) {
			options.add(branch.shellCommand());
		}
		int k = context.getSystem().choose("either", options);
		runBranch(fBranches.get(k), context, result);
		return null;
	}

	/** Runs a branch of either or the body of with; a step cannot end inside it. */
	static void runBranch(MStatement branch, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		context.getSystem().enterBranch();
		try {
			branch.execute(context, result);
		} catch (MProcessStep.Yield | MGotoStatement.Jump e) {
			throw new EvaluationFailedException("A step cannot end inside either or with.");
		} finally {
			context.getSystem().exitBranch();
		}
	}

	@Override
	protected String shellCommand() {
		List<String> parts = new ArrayList<>();
		for (MStatement branch : fBranches) {
			parts.add(branch.shellCommand());
		}
		return "either " + String.join(" | ", parts) + " end";
	}

	@Override
	public String toString() {
		return shellCommand();
	}

	@Override
	public void processWithVisitor(MStatementVisitor v) {
	}
}
