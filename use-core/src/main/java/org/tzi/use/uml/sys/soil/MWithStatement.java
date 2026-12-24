package org.tzi.use.uml.sys.soil;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.value.CollectionValue;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

/**
 * The statement {@code with v in S do T end}, PlusCal's with. It runs only in
 * a process step, which names the element of S to bind to v with a choice.
 * An empty S disables the step.
 */
public class MWithStatement extends MStatement {

	private final String fVarName;
	private final Expression fSet;
	private final MStatement fBody;

	public MWithStatement(String varName, Expression set, MStatement body) {
		fVarName = varName;
		fSet = set;
		fBody = body;
	}

	/** @return the name of the variable that the body binds */
	public String getVarName() {
		return fVarName;
	}

	/** @return the expression of the range */
	public Expression getRange() {
		return fSet;
	}

	public MStatement getBody() {
		return fBody;
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		String point = "with " + fVarName + " in " + fSet;
		Value set = EvalUtil.evaluateExpression(context, fSet);
		if (set.isUndefined()) {
			throw new EvaluationFailedException("The range of " + StringUtil.inQuotes(point) + " is undefined.");
		}
		// Number the elements in the order the value prints them: a set or a bag
		// sorted, a sequence or an ordered set as stored.
		CollectionValue collection = (CollectionValue) set;
		Collection<Value> ordered = set.isSet() || set.isBag() ? collection.getSortedElements()
				: collection.collection();
		List<Value> elements = new ArrayList<>();
		List<String> options = new ArrayList<>();
		for (Value element : ordered) {
			elements.add(element);
			options.add(element.toString());
		}
		if (elements.isEmpty()) {
			throw new EvaluationFailedException("The range of " + StringUtil.inQuotes(point)
					+ " is empty: the step is disabled.");
		}
		int k = context.getSystem().choose(point, options);
		context.getVarEnv().assign(fVarName, elements.get(k));
		MEitherStatement.runBranch(fBody, context, result);
		return null;
	}

	@Override
	protected String shellCommand() {
		return "with " + fVarName + " in " + fSet + " do " + fBody.shellCommand() + " end";
	}

	@Override
	public String toString() {
		return shellCommand();
	}

	@Override
	public void processWithVisitor(MStatementVisitor v) {
	}
}
