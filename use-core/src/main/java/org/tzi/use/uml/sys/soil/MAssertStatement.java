/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2010 Mark Richters, University of Bremen
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License as
 * published by the Free Software Foundation; either version 2 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 675 Mass Ave, Cambridge, MA 02139, USA.
 */

package org.tzi.use.uml.sys.soil;

import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.value.BooleanValue;
import org.tzi.use.uml.ocl.value.StringValue;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;


/**
 * The statement {@code assert cond} or {@code assert cond, 'message'}.
 * <p>
 * It does nothing when the condition is true. When the condition is false or
 * undefined, it fails like any other statement that cannot run, so USE undoes
 * the whole command and reports the condition and the message.
 */
public class MAssertStatement extends MStatement {

	private final Expression fCondition;

	/** A String constant, or {@code null} when the statement has no message. */
	private final Expression fMessage;

	public MAssertStatement(Expression condition, Expression message) {
		fCondition = condition;
		fMessage = message;
	}

	public Expression getCondition() {
		return fCondition;
	}

	public Expression getMessage() {
		return fMessage;
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		Value value = EvalUtil.evaluateExpression(context, fCondition, false);
		if (value.isDefined() && ((BooleanValue) value).isTrue()) {
			return null;
		}

		StringBuilder text = new StringBuilder("Assertion ");
		text.append(StringUtil.inQuotes(fCondition));
		text.append(value.isDefined() ? " is false." : " is undefined.");
		if (fMessage != null) {
			Value message = EvalUtil.evaluateExpression(context, fMessage, false);
			text.append("\n  ").append(((StringValue) message).value());
		}
		throw new EvaluationFailedException(text.toString());
	}

	@Override
	protected String shellCommand() {
		return "assert " + fCondition + (fMessage == null ? "" : ", " + fMessage);
	}

	@Override
	public String toString() {
		return shellCommand();
	}

	@Override
	public void processWithVisitor(MStatementVisitor v) throws Exception {
		v.visit(this);
	}
}
