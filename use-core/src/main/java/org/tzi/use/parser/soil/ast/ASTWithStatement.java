package org.tzi.use.parser.soil.ast;

import java.io.PrintWriter;

import org.antlr.runtime.Token;
import org.tzi.use.parser.ocl.ASTExpression;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.CollectionType;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.uml.sys.soil.MWithStatement;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.CompilationFailedException;

/** The statement {@code with v in S do T end}: a process step runs T with v bound to the element its choice names. */
public class ASTWithStatement extends ASTStatement {

	private final String fVarName;
	private final ASTExpression fSet;
	private final ASTStatement fBody;

	public ASTWithStatement(Token start, String varName, ASTExpression set, ASTStatement body) {
		super(start);
		fVarName = varName;
		fSet = set;
		fBody = body;
	}

	@Override
	protected MStatement generateStatement() throws CompilationFailedException {
		Expression set = generateExpression(fSet);
		if (!set.type().isTypeOfSet()) {
			throw new CompilationFailedException(this, "The range of with must be a Set, found "
					+ StringUtil.inQuotes(set.type()) + ".");
		}
		fSymtable.storeState();
		fSymtable.setType(fVarName, ((CollectionType) set.type()).elemType());
		MStatement body = generateStatement(fBody);
		fSymtable.restoreState(this);
		if (fBody.assigns(fVarName)) {
			throw new CompilationFailedException(this, "The body of with assigns its variable "
					+ StringUtil.inQuotes(fVarName) + ".");
		}
		fAssignedSet.add(fBody.fAssignedSet);
		return new MWithStatement(fVarName, set, body);
	}

	@Override
	protected void printTree(StringBuilder prelude, PrintWriter target) {
		target.println(prelude + "[WITH]");
	}

	@Override
	public String toString() {
		return "with " + fVarName + " in " + fSet.getStringRep() + " do ... end";
	}
}
