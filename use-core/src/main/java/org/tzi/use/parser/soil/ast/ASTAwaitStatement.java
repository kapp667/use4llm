package org.tzi.use.parser.soil.ast;

import java.io.PrintWriter;

import org.antlr.runtime.Token;
import org.tzi.use.parser.ocl.ASTExpression;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.sys.soil.MAwaitStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.util.soil.exceptions.CompilationFailedException;

/**
 * The SOIL statement {@code await cond}. It is allowed only in the top-level
 * sequence of an operation body; {@link ASTStatement} checks the position once
 * the body is compiled.
 */
public class ASTAwaitStatement extends ASTStatement {

	private final ASTExpression fCondition;

	public ASTAwaitStatement(Token start, ASTExpression condition) {
		super(start);
		fCondition = condition;
	}

	@Override
	protected MStatement generateStatement() throws CompilationFailedException {
		Expression condition = generateExpression(fCondition);
		if (!condition.type().isTypeOfBoolean()) {
			throw new CompilationFailedException(this,
					"Await condition must be of Boolean type, found " + condition.type() + ".");
		}
		MAwaitStatement await = new MAwaitStatement(condition);
		if (!fSymtable.addAwait(await, this)) {
			throw new CompilationFailedException(this, "await is allowed only in an operation body");
		}
		return await;
	}

	@Override
	protected void printTree(StringBuilder prelude, PrintWriter target) {
		target.println(prelude + "[AWAIT]");
	}

	@Override
	public String toString() {
		return "await " + fCondition.getStringRep();
	}
}
