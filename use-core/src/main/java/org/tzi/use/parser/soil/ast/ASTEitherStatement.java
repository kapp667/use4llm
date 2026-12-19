package org.tzi.use.parser.soil.ast;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

import org.antlr.runtime.Token;
import org.tzi.use.uml.sys.soil.MEitherStatement;
import org.tzi.use.uml.sys.soil.MStatement;
import org.tzi.use.util.soil.exceptions.CompilationFailedException;

/** The statement {@code either S1 | S2 | ... end}: a process step runs the branch its choice names. */
public class ASTEitherStatement extends ASTStatement {

	private final List<ASTStatement> fBranches;

	public ASTEitherStatement(Token start, List<ASTStatement> branches) {
		super(start);
		fBranches = branches;
	}

	@Override
	protected MStatement generateStatement() throws CompilationFailedException {
		List<MStatement> branches = new ArrayList<>();
		for (ASTStatement branch : fBranches) {
			fSymtable.storeState();
			branches.add(generateStatement(branch));
			fSymtable.restoreState(this);
			fAssignedSet.add(branch.fAssignedSet);
		}
		return new MEitherStatement(branches);
	}

	@Override
	protected void printTree(StringBuilder prelude, PrintWriter target) {
		target.println(prelude + "[EITHER]");
	}

	@Override
	public String toString() {
		return "either ... end";
	}
}
