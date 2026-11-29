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

package org.tzi.use.parser.soil.ast;

import java.io.PrintWriter;

import org.antlr.runtime.Token;
import org.tzi.use.parser.ocl.ASTExpression;
import org.tzi.use.parser.ocl.ASTStringLiteral;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.sys.soil.MAssertStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.util.soil.exceptions.CompilationFailedException;


/**
 * The statement {@code assert cond} or {@code assert cond, 'message'}.
 * <p>
 * The condition must be of Boolean type. The message is a string literal.
 */
public class ASTAssertStatement extends ASTStatement {

	private final ASTExpression fCondition;

	/** The message literal, or {@code null} when the statement has none. */
	private final ASTStringLiteral fMessage;

	public ASTAssertStatement(Token start, ASTExpression condition, Token message) {
		super(start);
		fCondition = condition;
		fMessage = message == null ? null : new ASTStringLiteral(message);
	}

	@Override
	protected MStatement generateStatement() throws CompilationFailedException {
		Expression condition = generateExpression(fCondition);
		if (!condition.type().isTypeOfBoolean()) {
			throw new CompilationFailedException(this,
					"Assertion condition must be of Boolean type, found "
					+ condition.type() + ".");
		}
		Expression message = fMessage == null ? null : generateExpression(fMessage);
		return new MAssertStatement(condition, message);
	}

	@Override
	protected void printTree(StringBuilder prelude, PrintWriter target) {
		target.println(prelude + "[ASSERT]");
	}

	@Override
	public String toString() {
		return "assert " + fCondition.getStringRep()
				+ (fMessage == null ? "" : ", " + fMessage);
	}
}
