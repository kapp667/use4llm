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
import org.tzi.use.uml.sys.soil.MLabelledStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.CompilationFailedException;


/**
 * A statement marked with a label, {@code label L: stmt}.
 * <p>
 * The label names a point where a translator may split an operation. It
 * changes nothing in USE, so the statement compiles to its inner statement
 * wrapped in an {@link MLabelledStatement}.
 * <p>
 * A label must be followed by a statement, may not be followed by another
 * label, and may not repeat a name already used in the same compiled body.
 */
public class ASTLabelledStatement extends ASTStatement {

	private String fName;

	private ASTStatement fStatement;


	/**
	 * Constructs a new ASTLabelledStatement node.
	 * @param start the first token of the labelled statement.
	 * @param name the label.
	 * @param statement the statement the label marks.
	 */
	public ASTLabelledStatement(Token start, String name, ASTStatement statement) {
		super(start);
		fName = name;
		fStatement = statement;
	}

	@Override
	protected MStatement generateStatement() throws CompilationFailedException {

		if (fStatement.isEmptyStatement()) {
			throw new CompilationFailedException(this,
					"Label " + StringUtil.inQuotes(fName) + " is not followed by a statement");
		}

		if (fStatement instanceof ASTLabelledStatement) {
			String second = ((ASTLabelledStatement) fStatement).fName;
			throw new CompilationFailedException(this,
					"Label " + StringUtil.inQuotes(second) + " cannot carry a second label");
		}

		if (!fSymtable.addLabel(fName)) {
			throw new CompilationFailedException(this,
					"Label " + StringUtil.inQuotes(fName) + " is used twice in the same operation");
		}

		MStatement statement = generateStatement(fStatement);
		fAssignedSet.add(fStatement.fAssignedSet);
		fBoundSet.add(fStatement.fBoundSet);

		return new MLabelledStatement(fName, statement);
	}


	@Override
	protected void printTree(StringBuilder prelude, PrintWriter target) {
		target.println(prelude + "[LABEL " + fName + "]");

		if (prelude.length() == 0) {
			prelude.append("+-");
		} else {
			prelude.insert(0, "| ");
		}
		fStatement.printTree(prelude, target);
		prelude.delete(0, 2);
	}


	@Override
	public String toString() {
		return "label " + fName + ": " + fStatement;
	}
}
