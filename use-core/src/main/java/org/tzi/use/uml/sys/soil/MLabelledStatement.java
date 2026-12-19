/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2010 Mark Richters, University of Bremen
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.tzi.use.uml.sys.soil;

import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

/**
 * A statement marked with a label. The label changes nothing: the statement
 * runs as its inner statement does, and it ends in the same state.
 */
public class MLabelledStatement extends MStatement {

	private final String fName;

	private final MStatement fStatement;

	/**
	 * Constructs a new labelled statement.
	 *
	 * @param name The label.
	 * @param statement The statement the label marks.
	 */
	public MLabelledStatement(String name, MStatement statement) {
		fName = name;
		fStatement = statement;
		if (statement instanceof MWhileStatement) {
			((MWhileStatement) statement).setLabel(name);
		}
	}

	/**
	 * @return the label
	 */
	public String getName() {
		return fName;
	}

	/**
	 * @return the statement the label marks
	 */
	public MStatement getStatement() {
		return fStatement;
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		if (MProcessStep.active(context)) {
			MProcessStep.yieldAt(fName);
		}
		return fStatement.execute(context, result);
	}

	@Override
	protected String shellCommand() {
		return "label " + fName + ": " + fStatement.shellCommand();
	}

	@Override
	protected void toConcreteSyntax(StringBuilder indent, String indentIncrease, StringBuilder target) {
		target.append(indent);
		target.append("label ");
		target.append(fName);
		target.append(":\n");
		fStatement.toConcreteSyntax(indent, indentIncrease, target);
	}

	@Override
	public String toString() {
		return shellCommand();
	}

	@Override
	public void processWithVisitor(MStatementVisitor v) throws Exception {
		v.visit(this);
	}

	@Override
	public boolean resume(String label, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		if (fName.equals(label)) {
			fStatement.execute(context, result);
			return true;
		}
		return fStatement.resume(label, context, result);
	}
}
