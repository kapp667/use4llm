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

import org.tzi.use.uml.mm.MOperation;
import org.tzi.use.uml.ocl.expr.Expression;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MObject;
import org.tzi.use.uml.sys.MOperationCall;
import org.tzi.use.uml.sys.MSystemException;
import org.tzi.use.uml.sys.StatementEvaluationResult;
import org.tzi.use.uml.sys.ppcHandling.ExpressionPPCHandler;
import org.tzi.use.uml.sys.ppcHandling.SoilPPCHandler;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

/**
 * Statement for an operation call to an
 * operation which is defined with a soil body.
 * 
 * @author Daniel Gent
 * 
 */
public class MObjectOperationCallStatement extends MOperationCallStatement {
    /** Expression which leads to an object to send the operation call to. */
	private Expression fObject;
	
	/** The operation to call. */
	private MOperation fOperation;
	
	/** argument expressions */
	private Expression[] fArguments;
	
    /**
     * Constructs a new operation call statement, to call
     * an operation that has a SOIL body.
     * 
     * @param object Expression which leads to an object to send the operation call to.
     * @param operation The operation to call.
     * @param arguments Mapping of argument names to value expressions
     */
	public MObjectOperationCallStatement(Expression object, MOperation operation, Expression[] arguments) {
        fObject = object;
        fOperation = operation;
        fArguments = arguments;
    }

    /**
	 * @return the fObject
	 */
	public Expression getObject() {
		return fObject;
	}

	/**
	 * @return the fOperation
	 */
	public MOperation getOperation() {
		return fOperation;
	}

	/**
	 * @return the fArguments
	 */
	public Expression[] getArguments() {
		return fArguments;
	}

	/**
     * The return type of the called operation.
     * 
     * @return
     */
    public Type getReturnType() {
        return fOperation.resultType();
    }

    private static final java.util.concurrent.atomic.AtomicInteger KEYS = new java.util.concurrent.atomic.AtomicInteger();

    /** Not an identifier, so no label can have it: a held process runs on from this call with it. */
    private final String fKey = "#call" + KEYS.incrementAndGet();

    /** Set by {@link MProcessStep#checkBody}: a label, a goto or the end of a turn or body follows this call. */
    private boolean fStepEndsAfter;

    void setStepEndsAfter(boolean stepEndsAfter) {
        fStepEndsAfter = stepEndsAfter;
    }

    /** @return the label-like key under which a held process runs on inside the procedure this statement called */
    public String resumeKey() {
        return fKey;
    }

    /** Runs on the procedure call that a held process made here, then reports a match so the caller runs on after it. */
    @Override
    public boolean resume(String label, SoilEvaluationContext context, StatementEvaluationResult result)
            throws EvaluationFailedException {
        if (!fKey.equals(label)) {
            return false;
        }
        java.util.Map.Entry<MOperationCall, String> held = context.getSystem().takeResumingCall();
        runCall(context, result, held.getKey(), held.getKey().getOperation().getStatement(), held.getValue(), true);
        return true;
    }

    @Override
    public Value execute(SoilEvaluationContext context, StatementEvaluationResult result) throws EvaluationFailedException {

        // just to check if self exists
        MObject self = EvalUtil.evaluateObjectExpression(context, fObject);

        MOperation operation = self.cls().operation(fOperation.name(), true);
        MStatement operationBody = operation.getStatement();
        if (operation.isProcess()) {
            throw new EvaluationFailedException("Operation `" + operation.cls().name() + "::" + operation.name()
                    + "' is the body of a process; run its steps with `step " + self.name() + "'.");
        }
        boolean procedure = context.getSystem().inProcessStep() && MProcessStep.isProcedure(operation);
        if (procedure) {
            String name = "Procedure `" + operation.cls().name() + "::" + operation.name() + "'";
            String error = MProcessStep.checkProcedureBody(operationBody);
            if (error != null) {
                throw new EvaluationFailedException("In procedure `" + operation.cls().name() + "::" + operation.name() + "': " + error + ".");
            }
            if (operation.hasResultType()) {
                throw new EvaluationFailedException(name + " has a result type; a procedure returns no value.");
            }
            if (context.getSystem().isCallOpen(operation)) {
                throw new EvaluationFailedException(name + " is already open in this process; a procedure cannot call itself.");
            }
            if (!fStepEndsAfter) {
                throw new EvaluationFailedException(name + " is called from `" + shellCommand()
                        + "', which no label, goto or end of a loop turn or body follows; label the statement after the call.");
            }
        }

        // evaluate arguments
        Value[] arguments = new Value[fArguments.length];
        int i = 0;
        for (Expression argument : fArguments) {
            Value argValue = EvalUtil.evaluateExpression(context, argument, false);
            arguments[i] = argValue;
            ++i;
        }
        
        MOperationCall operationCall = new MOperationCall(this, self, operation, arguments);

        operationCall.setPreferredPPCHandler(context.isInExpression() ? ExpressionPPCHandler
                .getDefaultOutputHandler() : SoilPPCHandler.getDefaultOutputHandler());

        try {
            context.getSystem().enterNonQueryOperation(context, result, operationCall, false);
        } catch (MSystemException e1) {
            throw new EvaluationFailedException(e1);
        }
        return runCall(context, result, operationCall, operationBody, null, procedure);
    }

    /** Runs an entered call's body from its start, or from label, to its end, then exits the call unless a procedure step holds it. */
    private Value runCall(SoilEvaluationContext context, StatementEvaluationResult result, MOperationCall operationCall,
            MStatement operationBody, String label, boolean procedure) throws EvaluationFailedException {
        Value resultValue = null;
        boolean blocked = false;
        
        try {
            MGotoStatement.runBody(operationBody, label, context, result);

            if (fOperation.hasResultType()) {
                resultValue = context.getVarEnv().lookUp("result");
                return resultValue;
            } else {
            	return null;
            }
        } catch (MProcessStep.Yield y) {
            blocked = true;
            throw y;
        } catch (MAwaitStatement.Blocked b) {
            if (procedure) {
                blocked = true;
                throw b;
            }
            if (context.getSystem().blockCall(this, operationCall, operationBody, b.getAwait())) {
                blocked = true;
                return null;
            }
            operationCall.setExecutionFailed(true);
            throw new EvaluationFailedException("Call `" + shellCommand() + "' blocked at `" + b.getAwait()
                    + "' inside another call or a compound command. Only a call that is a whole shell command can block.");
        } catch (EvaluationFailedException | RuntimeException e) {
            operationCall.setExecutionFailed(true);
            throw e;
        } finally {
          if (!blocked) {
            MOperationCall currentOperation = context.getSystem().getCurrentOperation();

            if (currentOperation == null) {
                throw new EvaluationFailedException("No current operation");
            }

            if (null != null) {
                currentOperation.setPreferredPPCHandler(null);
            }

            try {
                context.getSystem().exitNonQueryOperation(context, result, resultValue);
            } catch (MSystemException e) {
                // A missing result leaves an operation open for another opexit, but the body of this call has ended.
                if (!operationCall.exited()) {
                    context.getSystem().exitCurrentNonQueryOperation(context, result);
                }
                throw new EvaluationFailedException(e);
            }
            
            result.prependToInverseStatement(
					new MOperationCallInverseStatement(operationCall));
          }
        }
    }

    @Override
    protected String shellCommand() {
        StringBuilder result = new StringBuilder();

        result.append(fObject);
        result.append(".");
        result.append(fOperation.name());
        result.append("(");
        StringUtil.fmtSeq(result, fArguments, ", ");
        result.append(")");

        return result.toString();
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
