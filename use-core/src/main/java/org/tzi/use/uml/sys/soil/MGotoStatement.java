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
 * The statement {@code goto L}: control moves to the statement labelled
 * {@code L} in the same operation body. The statement throws a {@link Jump},
 * and {@link #runBody} runs the body again from the label.
 */
public class MGotoStatement extends MStatement {

	/** The signal a goto sends up to the operation body that holds its label. */
	public static final class Jump extends RuntimeException {
		private static final long serialVersionUID = 1L;
		private final String fLabel;
		Jump(String label) {
			super(null, null, false, false);
			fLabel = label;
		}
		public String getLabel() {
			return fLabel;
		}
	}

	private final String fName;

	public MGotoStatement(String name) {
		fName = name;
	}

	public String getName() {
		return fName;
	}

	/**
	 * Runs an operation body, and runs it from the label of each goto it executes.
	 */
	public static void runBody(MStatement body, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		runBody(body, null, context, result);
	}

	/** Runs an operation body from label (from its start when label is null), following gotos. */
	public static void runBody(MStatement body, String label, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		while (true) {
			if (Thread.currentThread().isInterrupted()) {
				throw new EvaluationFailedException("Execution of goto interrupted.");
			}
			try {
				if (label == null) {
					body.execute(context, result);
				} else if (!body.resume(label, context, result)) {
					throw new IllegalStateException("goto " + label + ": the body holds no such label");
				}
				return;
			} catch (Jump j) {
				label = j.fLabel;
			}
		}
	}

	@Override
	public Value execute(SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		if (MProcessStep.active(context)) {
			MProcessStep.yieldAt(fName);
		}
		throw new Jump(fName);
	}

	@Override
	protected String shellCommand() {
		return "goto " + fName;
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
