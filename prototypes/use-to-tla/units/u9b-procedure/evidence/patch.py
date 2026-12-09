import sys
root = sys.argv[1] + "/use-core/src/main/java/org/tzi/use/uml/sys/"
def patch(path, pairs):
    raw = open(root + path, newline="").read()
    crlf = "\r\n" in raw
    text = raw.replace("\r\n", "\n")
    for old, new in pairs:
        if text.count(old) != 1:
            sys.exit(f"{path}: {text.count(old)} matches for {old[:60]!r}")
        text = text.replace(old, new)
    open(root + path, "w", newline="").write(text.replace("\n", "\r\n") if crlf else text)

patch("MOperationCall.java", [(
"""	/**
	 * Returns a String with information about the caller.""",
"""	/** @return the statement that made this call, or null when an expression made it */
	public MStatement getCallerStatement() {
		return fCallerStatement;
	}

	/**
	 * Returns a String with information about the caller.""")])

patch("MSystem.java", [
("""	/** A process between two steps: its call, its frame and its program counter, a label or a false await. */
	private static final class HeldProcess {
		MOperationCall fCall;
		Map<String, Value> fFrame;
		String fLabel;
		org.tzi.use.uml.sys.soil.MAwaitStatement fAwait;
	}
""",
"""	/**
	 * A process between two steps: its calls, the process call first and then
	 * each open procedure call, each with its frame, and the program counter of
	 * the last call, a label or a false await. Every other call is at the
	 * statement that made the next call.
	 */
	private static final class HeldProcess {
		List<MOperationCall> fCalls = new ArrayList<>();
		List<Map<String, Value>> fFrames = new ArrayList<>();
		String fLabel;
		org.tzi.use.uml.sys.soil.MAwaitStatement fAwait;
	}

	/** The procedure calls a step runs on, each with the key it runs on from, taken by the call statements in order. */
	private final java.util.ArrayDeque<Map.Entry<MOperationCall, String>> fResuming = new java.util.ArrayDeque<>();

	/** @return the next procedure call a resumed step runs on, with the key it runs on from */
	public Map.Entry<MOperationCall, String> takeResumingCall() {
		return fResuming.poll();
	}

	private static String resumeKey(MOperationCall call) {
		return ((org.tzi.use.uml.sys.soil.MObjectOperationCallStatement) call.getCallerStatement()).resumeKey();
	}
"""),
("""	/** @return whether the only open call runs a process operation, so that a label ends the step */
	public boolean inProcessStep() {
		return fCallStack.size() == 1 && fCallStack.peek().getOperation().isProcess();
	}
""",
"""	/**
	 * @return whether the first open call runs a process operation and every
	 *         other open call runs a procedure, so that a label ends the step
	 */
	public boolean inProcessStep() {
		if (fCallStack.isEmpty() || !fCallStack.peekLast().getOperation().isProcess()) {
			return false;
		}
		for (MOperationCall call : fCallStack) {
			if (call != fCallStack.peekLast() && !org.tzi.use.uml.sys.soil.MProcessStep.isProcedure(call.getOperation())) {
				return false;
			}
		}
		return true;
	}

	/** @return whether an open call runs the operation */
	public boolean isCallOpen(org.tzi.use.uml.mm.MOperation op) {
		for (MOperationCall call : fCallStack) {
			if (call.getOperation() == op) {
				return true;
			}
		}
		return false;
	}
"""),
("""		if (held != null && held.fAwait != null) {
			return name + " blocked at " + held.fAwait + ".";
		}
		return name + " at label " + (held != null ? held.fLabel : org.tzi.use.uml.sys.soil.MProcessStep.firstLabel(op.getStatement())) + ".";
	}""",
"""		StringBuilder in = new StringBuilder();
		for (int i = held == null ? 0 : held.fCalls.size() - 1; i > 0; i--) {
			org.tzi.use.uml.mm.MOperation proc = held.fCalls.get(i).getOperation();
			in.append(" in ").append(proc.cls().name()).append("::").append(proc.name());
		}
		if (held != null && held.fAwait != null) {
			return name + " blocked at " + held.fAwait + in + ".";
		}
		return name + " at label " + (held != null ? held.fLabel : org.tzi.use.uml.sys.soil.MProcessStep.firstLabel(op.getStatement())) + in + ".";
	}"""),
("""			call = held.fCall;
			fVariableEnvironment.pushFrame(false);
			fVariableEnvironment.assign(held.fFrame);
			fCallStack.push(call);
			if (held.fAwait != null) {
				boolean holds;
				try {
					holds = held.fAwait.holds(context);
				} catch (EvaluationFailedException e) {
					fCallStack.pop();
					fVariableEnvironment.popFrame();
					throw new EvaluationFailedException(e.getMessage() + " " + name + " stays blocked.");
				}
				if (!holds) {
					fCallStack.pop();
					fVariableEnvironment.popFrame();
					throw new EvaluationFailedException(name + " is still blocked: " + inQuotes(held.fAwait.getCondition()) + " is false.");
				}
				from = held.fAwait.resumeKey();
			} else {
				from = held.fLabel;
			}
		}
		String end;
		try {""",
"""			call = held.fCalls.get(0);
			for (int i = 0; i < held.fCalls.size(); i++) {
				fVariableEnvironment.pushFrame(false);
				fVariableEnvironment.assign(held.fFrames.get(i));
				fCallStack.push(held.fCalls.get(i));
			}
			if (held.fAwait != null) {
				boolean holds;
				try {
					holds = held.fAwait.holds(context);
				} catch (EvaluationFailedException e) {
					popHeld(held);
					throw new EvaluationFailedException(e.getMessage() + " " + name + " stays blocked.");
				}
				if (!holds) {
					popHeld(held);
					throw new EvaluationFailedException(name + " is still blocked: " + inQuotes(held.fAwait.getCondition()) + " is false.");
				}
			}
			String top = held.fAwait != null ? held.fAwait.resumeKey() : held.fLabel;
			for (int i = 1; i < held.fCalls.size(); i++) {
				String pc = i + 1 < held.fCalls.size() ? resumeKey(held.fCalls.get(i + 1)) : top;
				fResuming.add(new java.util.AbstractMap.SimpleEntry<>(held.fCalls.get(i), pc));
			}
			from = held.fCalls.size() > 1 ? resumeKey(held.fCalls.get(1)) : top;
		}
		String end;
		try {"""),
("""			throw new EvaluationFailedException(e.getMessage() + " The step of " + self.name() + " is undone.");
		}
		if (end == null) {""",
"""			throw new EvaluationFailedException(e.getMessage() + " The step of " + self.name() + " is undone.");
		} finally {
			fResuming.clear();
		}
		if (end == null) {"""),
("""		HeldProcess held = new HeldProcess();
		held.fCall = call;
		held.fLabel = label;
		held.fAwait = await;
		held.fFrame = new HashMap<>(fVariableEnvironment.getCurrentMappings());
		fCallStack.pop();
		fVariableEnvironment.popFrame();
		fHeldProcesses.put(self, held);
		return describeProcess(self, call.getOperation());
	}""",
"""		HeldProcess held = new HeldProcess();
		held.fLabel = label;
		held.fAwait = await;
		while (!fCallStack.isEmpty()) {
			held.fFrames.add(0, new HashMap<>(fVariableEnvironment.getCurrentMappings()));
			held.fCalls.add(0, fCallStack.pop());
			fVariableEnvironment.popFrame();
		}
		fHeldProcesses.put(self, held);
		return describeProcess(self, call.getOperation());
	}

	private void popHeld(HeldProcess held) {
		for (int i = 0; i < held.fCalls.size(); i++) {
			fCallStack.pop();
			fVariableEnvironment.popFrame();
		}
	}"""),
])

patch("soil/MProcessStep.java", [
("""	public static String checkBody(MStatement body) {
		if (firstLabel(body) == null) {
			return "the body of a process operation must start with a label";
		}
		return check(body, false);
	}

	private static String check(MStatement s, boolean labelled) {
		if (s instanceof MLabelledStatement) {
			return check(((MLabelledStatement) s).getStatement(), true);
		}
		if (s instanceof MWhileStatement) {
			if (!labelled) {
				return "a while loop in a process body must be labelled";
			}
			return check(((MWhileStatement) s).getBody(), false);
		}""",
"""	public static String checkBody(MStatement body) {
		if (firstLabel(body) == null) {
			return "the body of a process operation must start with a label";
		}
		return check(body, false, true);
	}

	/** @return whether a process step runs the operation as a PlusCal procedure: its body holds a label */
	public static boolean isProcedure(org.tzi.use.uml.mm.MOperation op) {
		return op.getStatement() != null && holdsLabel(op.getStatement());
	}

	/** Checks the labelling rules of {@link #checkBody} on a procedure body. @return the first broken rule, or null */
	public static String checkProcedureBody(MStatement body) {
		if (firstLabel(body) == null) {
			return "the body of a procedure must start with a label";
		}
		String error = check(body, false, true);
		return error == null ? null : error.replace("process body", "procedure body");
	}

	/**
	 * @param stepEndsAfter whether a step ends right after s: a label or a goto
	 *        follows, or the end of a while turn or of the body. A call records it,
	 *        because a call of a procedure must be followed by one (PlusCal rule 18).
	 */
	private static String check(MStatement s, boolean labelled, boolean stepEndsAfter) {
		if (s instanceof MObjectOperationCallStatement) {
			((MObjectOperationCallStatement) s).setStepEndsAfter(stepEndsAfter);
			return null;
		}
		if (s instanceof MLabelledStatement) {
			return check(((MLabelledStatement) s).getStatement(), true, stepEndsAfter);
		}
		if (s instanceof MWhileStatement) {
			if (!labelled) {
				return "a while loop in a process body must be labelled";
			}
			return check(((MWhileStatement) s).getBody(), false, true);
		}"""),
("""		if (s instanceof MBlockStatement) {
			return check(((MBlockStatement) s).getBody(), false);
		}
		if (s instanceof MConditionalExecutionStatement) {
			MConditionalExecutionStatement c = (MConditionalExecutionStatement) s;
			String error = check(c.getThenStatement(), false);
			return error != null ? error : check(c.getElseStatement(), false);
		}""",
"""		if (s instanceof MBlockStatement) {
			return check(((MBlockStatement) s).getBody(), false, stepEndsAfter);
		}
		if (s instanceof MConditionalExecutionStatement) {
			MConditionalExecutionStatement c = (MConditionalExecutionStatement) s;
			String error = check(c.getThenStatement(), false, stepEndsAfter);
			return error != null ? error : check(c.getElseStatement(), false, stepEndsAfter);
		}"""),
("""				MStatement current = statements.get(i);
				String error = check(current, false);""",
"""				MStatement current = statements.get(i);
				boolean next = i + 1 < statements.size() ? statements.get(i + 1) instanceof MLabelledStatement
						|| statements.get(i + 1) instanceof MGotoStatement : stepEndsAfter;
				String error = check(current, false, next);"""),
])

patch("soil/MObjectOperationCallStatement.java", [
("""    @Override
    public Value execute(SoilEvaluationContext context, StatementEvaluationResult result) throws EvaluationFailedException {
""",
"""    private static final java.util.concurrent.atomic.AtomicInteger KEYS = new java.util.concurrent.atomic.AtomicInteger();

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
"""),
("""                    + "' is the body of a process; run its steps with `step " + self.name() + "'.");
        }
""",
"""                    + "' is the body of a process; run its steps with `step " + self.name() + "'.");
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
"""),
("""        try {
            context.getSystem().enterNonQueryOperation(context, result, operationCall, false);
        } catch (MSystemException e1) {
            throw new EvaluationFailedException(e1);
        }

        Value resultValue = null;
        boolean blocked = false;
        
        try {
            MGotoStatement.runBody(operationBody, context, result);
""",
"""        try {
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
"""),
("""        } catch (MAwaitStatement.Blocked b) {
            if (context.getSystem().blockCall(""",
"""        } catch (MProcessStep.Yield y) {
            blocked = true;
            throw y;
        } catch (MAwaitStatement.Blocked b) {
            if (procedure) {
                blocked = true;
                throw b;
            }
            if (context.getSystem().blockCall("""),
])
print("patched")
