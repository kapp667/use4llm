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

package org.tzi.use.parser.soil.ast;

import java.io.PrintWriter;

import org.antlr.runtime.Token;
import org.tzi.use.uml.sys.soil.MGotoStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.CompilationFailedException;

/**
 * The statement {@code goto L}. It is allowed only in an operation body, and
 * {@link ASTStatement#generateStatement(org.tzi.use.parser.Context, org.tzi.use.uml.mm.MOperation)}
 * checks its label once the whole body is compiled.
 */
public class ASTGotoStatement extends ASTStatement {

	private final String fName;

	public ASTGotoStatement(Token start, String name) {
		super(start);
		fName = name;
	}

	public String getName() {
		return fName;
	}

	@Override
	protected MStatement generateStatement() throws CompilationFailedException {
		if (!fSymtable.addGoto(this)) {
			throw new CompilationFailedException(this,
					"goto " + StringUtil.inQuotes(fName) + " is allowed only in an operation body");
		}
		return new MGotoStatement(fName);
	}

	@Override
	protected void printTree(StringBuilder prelude, PrintWriter target) {
		target.println(prelude + "[GOTO " + fName + "]");
	}

	@Override
	public String toString() {
		return "goto " + fName;
	}
}
