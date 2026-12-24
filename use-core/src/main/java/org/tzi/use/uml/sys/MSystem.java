/*
 * USE - UML based specification environment
 * Copyright (C) 1999-2004 Mark Richters, University of Bremen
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

package org.tzi.use.uml.sys;

import java.util.Comparator;
import java.util.TreeMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.tzi.use.uml.mm.MAttribute;
import org.tzi.use.uml.ocl.expr.Expression;
import com.google.common.eventbus.EventBus;
import org.tzi.use.config.Options;
import org.tzi.use.gen.tool.GGenerator;
import org.tzi.use.parser.generator.ASSLCompiler;
import org.tzi.use.uml.mm.*;
import org.tzi.use.uml.mm.statemachines.MRegion;
import org.tzi.use.uml.mm.statemachines.MStateMachine;
import org.tzi.use.uml.mm.statemachines.MTransition;
import org.tzi.use.uml.ocl.expr.EvalContext;
import org.tzi.use.uml.ocl.expr.Evaluator;
import org.tzi.use.uml.ocl.expr.MultiplicityViolationException;
import org.tzi.use.uml.ocl.expr.RefusedQueryException;
import org.tzi.use.uml.ocl.expr.VarDecl;
import org.tzi.use.uml.ocl.type.Type;
import org.tzi.use.uml.ocl.value.BooleanValue;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.ocl.value.VarBindings;
import org.tzi.use.uml.sys.MSystemState.DeleteObjectResult;
import org.tzi.use.uml.sys.events.*;
import org.tzi.use.uml.sys.events.ClassInvariantChangedEvent.InvariantStateChange;
import org.tzi.use.uml.sys.events.tags.EventContext;
import org.tzi.use.uml.sys.ppcHandling.PPCHandler;
import org.tzi.use.uml.sys.ppcHandling.PostConditionCheckFailedException;
import org.tzi.use.uml.sys.ppcHandling.PreConditionCheckFailedException;
import org.tzi.use.uml.sys.soil.*;
import org.tzi.use.uml.sys.statemachines.MProtocolStateMachineInstance;
import org.tzi.use.uml.sys.statemachines.MProtocolStateMachineInstance.TransitionResult;
import org.tzi.use.util.Log;
import org.tzi.use.util.StringUtil;
import org.tzi.use.util.UniqueNameGenerator;
import org.tzi.use.util.soil.VariableEnvironment;
import org.tzi.use.util.soil.exceptions.EvaluationFailedException;

import java.io.InputStream;
import java.io.PrintWriter;
import java.util.*;

import static org.tzi.use.util.StringUtil.inQuotes;

/**
 * A system maintains a system state and provides functionality for doing state
 * transitions.
 * 
 * @author Fabian Buettner
 * @author Lars Hamann
 * @author Frank Hilken
 * @author Mark Richters
 */
public final class MSystem {
	/** The model of this system. */
	private final MModel fModel;

	/** The current system state. */
	private MSystemState fCurrentState;

	/** The set of all objects */
	private Map<String, MObject> fObjects;

	/** Handles creation of numbered object names considering undo */
	private UniqueNameGenerator fUniqueNameGenerator;

	/** Event bus for detailed events during execution **/
	private final EventBus eventBus = new EventBus("System change");

	/** Last called operation (used by test suite) */
	private MOperationCall lastOperationCall;

	/** Snapshot generator */
	private GGenerator fGenerator;

	/** The variables of this system */
	private VariableEnvironment fVariableEnvironment;

	/** Current override of pre- and postcondition handlers */
	private PPCHandler fPPCHandlerOverride;

	/** The stack of evaluation results of statements */
	private Deque<StatementEvaluationResult> fStatementEvaluationResults;

	/** The operation-call stack */
	private Deque<MOperationCall> fCallStack;

	/** Stack which is filled after an undo */
	private Deque<MStatement> fRedoStack;

	/**
	 * SOIL call stack with information about result of a statement and how to
	 * revert it.
	 */
	private Deque<StatementEvaluationResult> fCurrentlyEvaluatedStatements;

	/**
	 * True, if this system is used inside a test suite. Some operations need
	 * this information, e.g., the pre state has to be saved when there is no
	 * post condition
	 */
	private boolean isRunningTestSuite;
	/**
	 * Stack of variation points (system state backups) for the test suite.
	 */
	private final Stack<MSystemState> variationPointsStates = new Stack<>();
	/**
	 * Stack of variation points (variable backups) for the test suite.
	 */
	private final Stack<VariableEnvironment> variationPointsVars = new Stack<>();

	/**
	 * Count of open GUI elements that require updates on changes with derived
	 * elements.
	 */
	private int deriveUpdatableElementCount = 0;

	/**
	 * The current state of execution, to be able
	 * to identify undo operations. 
	 */
	private EventContext executionContext = EventContext.NORMAL_EXECUTION;

	/**
	 * constructs a new MSystem
	 * 
	 * @param model the model of this system
	 */
	public MSystem(MModel model) {
		fModel = model;
		init();
	}

	/**
	 * Initializes a system (used for new system instances and for
	 * {@link #reset()})
	 */
	private void init() {
		fObjects = new HashMap<>();
		fUniqueNameGenerator = new UniqueNameGenerator();
		fCurrentState = new MSystemState(fUniqueNameGenerator.generate("state#"), this);
		fGenerator = new GGenerator(this);
		fVariableEnvironment = new VariableEnvironment(fCurrentState);
		fStatementEvaluationResults = new ArrayDeque<>();
		fCallStack = new ArrayDeque<>();
		fRedoStack = new ArrayDeque<>();
		fCurrentlyEvaluatedStatements = new ArrayDeque<>();
		fBlockedCalls = new java.util.ArrayList<>();
		fNextBlockedCallId = 1;
		fWrittenHistory = new ArrayList<>();
		fHeldProcesses = new HashMap<>();
		fDoneProcesses = new HashSet<>();
	}

	/**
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

	private Map<MObject, HeldProcess> fHeldProcesses;

	private Set<MObject> fDoneProcesses;

	/**
	 * @return whether the first open call runs a process operation and every
	 *         other open call runs a procedure, so that a label ends the step
	 */
	/** True while {@link #atomicRun} runs a process body as one step of the atomic reading. */
	private boolean fAtomicRun = false;

	/** True while {@link #isEnabled} tries a step on a copy of the state. */
	private boolean fTrial = false;
	/** Why the last query was refused in the trial step of {@link #isEnabled}, or null. */
	private String fTrialRefusal;

	/** The number of options of the choice point that the last tried step lacked a choice for, else 0. */
	private int fNeeded;

	/** The choices left to the running process step, or null outside a step. */
	private java.util.Deque<Integer> fChoices;

	/** How many either branches and with bodies are running. */
	private int fBranchDepth;

	/**
	 * Takes the next choice of the running process step for a choice point.
	 * @return the index of the option chosen, from 0
	 */
	public int choose(String point, List<String> options) throws EvaluationFailedException {
		if (fChoices == null) {
			throw new EvaluationFailedException(inQuotes(point) + " runs only in a process step, which names its choice.");
		}
		if (fChoices.isEmpty()) {
			fNeeded = options.size();
			StringBuilder b = new StringBuilder("The step needs a choice at " + inQuotes(point) + ":");
			for (int i = 0; i < options.size(); i++) {
				b.append(i == 0 ? " " : ", ").append(i + 1).append(" for ").append(options.get(i));
			}
			throw new EvaluationFailedException(b.append(".").toString());
		}
		int k = fChoices.poll();
		if (k < 1 || k > options.size()) {
			throw new EvaluationFailedException("Choice " + k + " at " + inQuotes(point) + " is not between 1 and "
					+ options.size() + ".");
		}
		return k - 1;
	}

	public void enterBranch() {
		fBranchDepth++;
	}

	public void exitBranch() {
		fBranchDepth--;
	}

	/** @return whether an either branch or a with body is running, where a false await disables the step */
	public boolean inBranch() {
		return fBranchDepth > 0;
	}

	public boolean inProcessStep() {
		if (fAtomicRun || fCallStack.isEmpty() || !fCallStack.peekLast().getOperation().isProcess()) {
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

	/** @return the process operation of a class, or null */
	public static org.tzi.use.uml.mm.MOperation processOperation(org.tzi.use.uml.mm.MClass cls) {
		for (org.tzi.use.uml.mm.MOperation op : cls.allOperations()) {
			if (op.isProcess()) {
				return op;
			}
		}
		return null;
	}

	/** @return one line per process, sorted by name: where it is, blocked, or done */
	public List<String> describeProcesses() {
		List<String> lines = new ArrayList<>();
		List<MObject> objects = new ArrayList<>(fCurrentState.allObjects());
		objects.sort(Comparator.comparing(MObject::name));
		for (MObject o : objects) {
			org.tzi.use.uml.mm.MOperation op = processOperation(o.cls());
			if (op != null) {
				lines.add(describeProcess(o, op));
			}
		}
		return lines;
	}

	private String describeProcess(MObject o, org.tzi.use.uml.mm.MOperation op) {
		String name = "Process " + o.name();
		HeldProcess held = fHeldProcesses.get(o);
		if (fDoneProcesses.contains(o)) {
			return name + " is done.";
		}
		StringBuilder in = new StringBuilder();
		for (int i = held == null ? 0 : held.fCalls.size() - 1; i > 0; i--) {
			org.tzi.use.uml.mm.MOperation proc = held.fCalls.get(i).getOperation();
			in.append(" in ").append(proc.cls().name()).append("::").append(proc.name());
		}
		if (held != null && held.fAwait != null) {
			return name + " blocked at " + held.fAwait + in + ".";
		}
		return name + " at label " + (held != null ? held.fLabel : org.tzi.use.uml.sys.soil.MProcessStep.firstLabel(op.getStatement())) + in + ".";
	}

	/**
	 * Whether process self can take a step now, as TLA+'s {@code ENABLED} of its process action:
	 * some list of choices runs the step on a copy of the current state without a failure and
	 * without blocking at an await. The state is left as it was.
	 *
	 * @throws RefusedQueryException if a tried step fails after a query was refused: its result is unknown
	 */
	public boolean isEnabled(MObject self) {
		if (processOperation(self.cls()) == null) {
			throw new org.tzi.use.uml.ocl.expr.MultiplicityViolationException("oclIsEnabled(): object "
					+ inQuotes(self.name()) + " is not a process.");
		}
		if (fTrial || fChoices != null || !fCallStack.isEmpty()) {
			throw new org.tzi.use.uml.ocl.expr.MultiplicityViolationException(
					"oclIsEnabled() is evaluated only when no operation call or process step is open.");
		}
		if (fDoneProcesses.contains(self)) {
			return false;
		}
		java.util.Deque<List<Integer>> todo = new java.util.ArrayDeque<>();
		todo.push(new ArrayList<>());
		while (!todo.isEmpty()) {
			List<Integer> choices = todo.pop();
			int needed = tryStep(self, choices);
			if (needed < 0) {
				return true;
			}
			for (int i = needed; i >= 1; i--) {
				List<Integer> more = new ArrayList<>(choices);
				more.add(i);
				todo.push(more);
			}
		}
		return false;
	}

	/** @return -1 when the step runs with these choices, the number of options when it lacks one more choice, else 0 */
	private int tryStep(MObject self, List<Integer> choices) {
		MSystemState saved = fCurrentState;
		VariableEnvironment savedVars = fVariableEnvironment;
		Map<MObject, HeldProcess> savedHeld = new HashMap<>(fHeldProcesses);
		Set<MObject> savedDone = new HashSet<>(fDoneProcesses);
		int savedDepth = fBranchDepth;
		fCurrentState = new MSystemState("enabled#try", saved);
		fVariableEnvironment = new VariableEnvironment(fCurrentState);
		fTrial = true;
		fNeeded = 0;
		MStatement step = new org.tzi.use.uml.sys.soil.MProcessStep(self.name());
		StatementEvaluationResult result = new StatementEvaluationResult(step);
		fCurrentlyEvaluatedStatements.push(result);
		try {
			runProcessStep(self, step, choices, new SoilEvaluationContext(this), result);
			HeldProcess held = fHeldProcesses.get(self);
			return held != null && held.fAwait != null ? 0 : -1;
		} catch (EvaluationFailedException e) {
			if (fTrialRefusal != null) {
				throw new RefusedQueryException(fTrialRefusal);
			}
			// A step that fails is undone, as step p undoes it: no transition, as the spec's Fail.
			return fNeeded;
		} finally {
			fCurrentlyEvaluatedStatements.pop();
			fTrial = false;
			fTrialRefusal = null;
			fNeeded = 0;
			fCallStack.clear();
			fBranchDepth = savedDepth;
			fCurrentState = saved;
			fVariableEnvironment = savedVars;
			fHeldProcesses = savedHeld;
			fDoneProcesses = savedDone;
		}
	}

	/** The body of the shell command {@code step p}: one PlusCal step of process self, run inside {@link #execute}. */
	public void runProcessStep(MObject self, MStatement step, List<Integer> choices, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		org.tzi.use.uml.mm.MOperation op = processOperation(self.cls());
		String name = "Process " + self.name();
		if (op == null) {
			throw new EvaluationFailedException("Object " + inQuotes(self.name()) + " is not a process: class "
					+ inQuotes(self.cls().name()) + " has no process operation.");
		}
		if (fDoneProcesses.contains(self)) {
			throw new EvaluationFailedException(name + " is done.");
		}
		if (!fCallStack.isEmpty()) {
			throw new EvaluationFailedException("Cannot step " + self.name() + " while an operation call is open.");
		}
		HeldProcess held = fHeldProcesses.get(self);
		MSystemState pre = fTrial || fModel.refinement() == null ? null : new MSystemState("refines#pre", fCurrentState);
		MOperationCall call;
		String from;
		if (held == null) {
			call = new MOperationCall(step, self, op, new Value[0]);
			call.setPreferredPPCHandler(org.tzi.use.uml.sys.ppcHandling.SoilPPCHandler.getDefaultOutputHandler());
			try {
				enterNonQueryOperation(context, result, call, false);
			} catch (MSystemException e) {
				throw new EvaluationFailedException(e.getMessage());
			}
			from = org.tzi.use.uml.sys.soil.MProcessStep.firstLabel(op.getStatement());
		} else {
			call = held.fCalls.get(0);
			for (int i = 0; i < held.fCalls.size(); i++) {
				// A failed attempt of an earlier step is undone: a held call has not failed.
				held.fCalls.get(i).setExecutionFailed(false);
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
		int unused;
		fChoices = new java.util.ArrayDeque<>(choices);
		try {
			org.tzi.use.uml.sys.soil.MGotoStatement.runBody(op.getStatement(), from, context, result);
			end = null;
		} catch (org.tzi.use.uml.sys.soil.MProcessStep.Yield y) {
			end = holdProcess(self, call, y.getLabel(), null);
		} catch (org.tzi.use.uml.sys.soil.MAwaitStatement.Blocked b) {
			end = holdProcess(self, call, null, b.getAwait());
		} catch (EvaluationFailedException e) {
			call.setExecutionFailed(true);
			exitCurrentNonQueryOperation(context, result);
			throw new EvaluationFailedException(e.getMessage() + " The step of " + self.name() + " is undone.");
		} finally {
			fResuming.clear();
			unused = fChoices.size();
			fChoices = null;
		}
		if (end == null) {
			try {
				exitNonQueryOperation(context, result, null);
			} catch (MSystemException e) {
				throw new EvaluationFailedException(e.getMessage());
			}
			fHeldProcesses.remove(self);
			fDoneProcesses.add(self);
			end = name + " is done.";
		}
		String broken = unused > 0 || pre == null ? null : brokenRefinement(pre, step);
		if (unused > 0 || broken != null) {
			if (held != null) {
				fHeldProcesses.put(self, held);
			} else {
				fHeldProcesses.remove(self);
			}
			fDoneProcesses.remove(self);
			throw new EvaluationFailedException((unused > 0 ? "Step of " + self.name() + " used " + (choices.size() - unused)
					+ " of its " + choices.size() + " choices." : "Step of " + self.name() + " does not refine atomic: " + broken)
					+ " The step of " + self.name() + " is undone.");
		}
		if (fTrial) {
			return;
		}
		fWrittenHistory.addAll(getEvaluatedStatements());
		fWrittenHistory.add(step);
		fStatementEvaluationResults.clear();
		fRedoStack.clear();
		Log.println(end);
	}

	/**
	 * The check of `refines atomic' on a step from pre to the current state: the mapped state is
	 * unchanged (a stutter), or it is the state that some process body, run atomically from the
	 * mapped state before the step, gives.
	 *
	 * @return null when the step refines atomic, else why not
	 */
	private String brokenRefinement(MSystemState pre, MStatement step) {
		Map<String, Value> before = abstractState(pre, true);
		Map<String, Value> after = abstractState(fCurrentState, true);
		if (before.equals(after)) {
			return null;
		}
		List<MObject> procs = new ArrayList<>();
		for (MObject q : pre.allObjects()) {
			if (processOperation(q.cls()) != null) {
				procs.add(q);
			}
		}
		procs.sort(Comparator.comparing(MObject::name));
		for (MObject q : procs) {
			if (after.equals(atomicRun(q, pre, step))) {
				return null;
			}
		}
		String key = after.keySet().stream().filter(k -> !after.get(k).equals(before.get(k))).findFirst().orElse("?");
		return "the mapped value of " + key + " goes from " + before.get(key) + " to " + after.get(key)
				+ ", and no process body run atomically from the mapped state before the step gives the mapped state after it.";
	}

	/** @return every attribute of every object of s, by "object.attribute", mapped by `refines atomic' when mapped is true */
	private Map<String, Value> abstractState(MSystemState s, boolean mapped) {
		Map<MAttribute, Expression> refinement = fModel.refinement();
		Map<String, Value> m = new TreeMap<>();
		for (MObject o : s.allObjects()) {
			for (MAttribute a : o.cls().allAttributes()) {
				Expression e = mapped ? refinement.get(a) : null;
				m.put(o.name() + "." + a.name(), e == null ? o.state(s).attributeValue(a) : mappedValue(e, o, s));
			}
		}
		return m;
	}

	private static Value mappedValue(Expression e, MObject self, MSystemState s) {
		VarBindings b = new VarBindings(s);
		b.push("self", self.value());
		return new Evaluator().eval(e, s, b);
	}

	/**
	 * Runs the body of q's process operation as one step, labels ignored, on a copy of pre whose
	 * mapped attributes hold their mapped values. The current state is left as it was.
	 *
	 * @return the attributes after the run, or null when the run is not enabled (an await false,
	 *         a runtime error)
	 */
	private Map<String, Value> atomicRun(MObject q, MSystemState pre, MStatement step) {
		MSystemState saved = fCurrentState;
		VariableEnvironment savedVars = fVariableEnvironment;
		fCurrentState = new MSystemState("refines#run", pre);
		fVariableEnvironment = new VariableEnvironment(fCurrentState);
		fAtomicRun = true;
		try {
			for (Map.Entry<MAttribute, Expression> e : fModel.refinement().entrySet()) {
				for (MObject o : pre.allObjects()) {
					if (o.cls().allAttributes().contains(e.getKey())) {
						o.state(fCurrentState).setAttributeValue(e.getKey(), mappedValue(e.getValue(), o, pre));
					}
				}
			}
			org.tzi.use.uml.mm.MOperation op = processOperation(q.cls());
			SoilEvaluationContext context = new SoilEvaluationContext(this);
			StatementEvaluationResult result = new StatementEvaluationResult(step);
			MOperationCall call = new MOperationCall(step, q, op, new Value[0]);
			call.setPreferredPPCHandler(org.tzi.use.uml.sys.ppcHandling.DoNothingPPCHandler.getInstance());
			enterNonQueryOperation(context, result, call, false);
			org.tzi.use.uml.sys.soil.MGotoStatement.runBody(op.getStatement(), context, result);
			exitNonQueryOperation(context, result, null);
			return abstractState(fCurrentState, false);
		} catch (EvaluationFailedException | MSystemException | RuntimeException e) {
			return null;
		} finally {
			fAtomicRun = false;
			fCallStack.clear();
			fCurrentState = saved;
			fVariableEnvironment = savedVars;
		}
	}

	private String holdProcess(MObject self, MOperationCall call, String label, org.tzi.use.uml.sys.soil.MAwaitStatement await) {
		HeldProcess held = new HeldProcess();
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
	}

	/** A call stopped at an await: off the call stack, with its frame and program counter. */
	public static final class BlockedCall {
		private final int fId;
		private final MStatement fCallStatement;
		private final MOperationCall fCall;
		private final MStatement fBody;
		private java.util.Map<String, Value> fFrame;
		private org.tzi.use.uml.sys.soil.MAwaitStatement fAwait;

		BlockedCall(int id, MStatement callStatement, MOperationCall call, MStatement body) {
			fId = id;
			fCallStatement = callStatement;
			fCall = call;
			fBody = body;
		}

		public int getId() {
			return fId;
		}

		/** @return for example {@code Call 1 c.take() blocked at await self.n > 0.} */
		public String describe() {
			return "Call " + fId + " " + fCallStatement.getShellCommand() + " blocked at " + fAwait + ".";
		}
	}

	/** The calls blocked at an await, in the order they first blocked. */
	private java.util.List<BlockedCall> fBlockedCalls;

	private int fNextBlockedCallId;

	/** The commands before the last resume, which the undo stack no longer holds, and each resume, for {@link #writeSoilStatements}. */
	private List<MStatement> fWrittenHistory;

	public java.util.List<BlockedCall> getBlockedCalls() {
		return java.util.Collections.unmodifiableList(fBlockedCalls);
	}

	/**
	 * Takes the current call off the call stack as a blocked call, if it is
	 * the only call and the whole shell command.
	 *
	 * @return {@code false} if the call cannot block here
	 */
	public boolean blockCall(MStatement callStatement, MOperationCall call, MStatement body,
			org.tzi.use.uml.sys.soil.MAwaitStatement await) {
		if (fCallStack.size() != 1 || fCallStack.peek() != call || fCurrentlyEvaluatedStatements.size() != 1
				|| fCurrentlyEvaluatedStatements.peek().getEvaluatedStatement() != callStatement) {
			return false;
		}
		hold(new BlockedCall(fNextBlockedCallId++, callStatement, call, body), await);
		return true;
	}

	private void hold(BlockedCall blocked, org.tzi.use.uml.sys.soil.MAwaitStatement await) {
		blocked.fAwait = await;
		blocked.fFrame = new HashMap<>(fVariableEnvironment.getCurrentMappings());
		fCallStack.pop();
		fVariableEnvironment.popFrame();
		fBlockedCalls.add(blocked);
		Log.println(blocked.describe());
	}

	/**
	 * Runs blocked call {@code id} on from the statement after its await, if
	 * the await condition holds now, to its next await or its end.
	 */
	public void resumeBlockedCall(int id) throws MSystemException {
		execute(new org.tzi.use.uml.sys.soil.MAwaitStatement.Resume(id), true, false, true);
	}

	/** The body of {@link #resumeBlockedCall(int)}, run inside {@link #execute}. */
	public void runBlockedCall(int id, SoilEvaluationContext context, StatementEvaluationResult result)
			throws EvaluationFailedException {
		BlockedCall blocked = null;
		for (BlockedCall b : fBlockedCalls) {
			if (b.fId == id) {
				blocked = b;
			}
		}
		if (blocked == null) {
			throw new EvaluationFailedException("No blocked call " + id + ".");
		}
		if (!fCallStack.isEmpty()) {
			throw new EvaluationFailedException("Cannot resume call " + id + " while an operation call is open.");
		}
		String name = "Call " + id + " " + blocked.fCallStatement.getShellCommand();
		fVariableEnvironment.pushFrame(false);
		fVariableEnvironment.assign(blocked.fFrame);
		fCallStack.push(blocked.fCall);
		boolean holds;
		try {
			holds = blocked.fAwait.holds(context);
		} catch (EvaluationFailedException e) {
			fCallStack.pop();
			fVariableEnvironment.popFrame();
			throw new EvaluationFailedException(e.getMessage() + " " + name + " stays blocked.");
		}
		if (!holds) {
			fCallStack.pop();
			fVariableEnvironment.popFrame();
			throw new EvaluationFailedException(name + " is still blocked: "
					+ StringUtil.inQuotes(blocked.fAwait.getCondition()) + " is false.");
		}
		fBlockedCalls.remove(blocked);
		fWrittenHistory.addAll(getEvaluatedStatements());
		fWrittenHistory.add(new org.tzi.use.uml.sys.soil.MAwaitStatement.Resume(id));
		fStatementEvaluationResults.clear();
		fRedoStack.clear();
		String discarded = Options.LINE_SEPARATOR + name + " is discarded; the commands it ran before stay.";
		Value resultValue = null;
		try {
			org.tzi.use.uml.sys.soil.MGotoStatement.runBody(blocked.fBody, blocked.fAwait.resumeKey(), context, result);
			if (blocked.fCall.getOperation().hasResultType()) {
				resultValue = fVariableEnvironment.lookUp("result");
			}
		} catch (org.tzi.use.uml.sys.soil.MAwaitStatement.Blocked b) {
			hold(blocked, b.getAwait());
			return;
		} catch (EvaluationFailedException e) {
			blocked.fCall.setExecutionFailed(true);
			exitCurrentNonQueryOperation(context, result);
			throw new EvaluationFailedException(e.getMessage() + discarded);
		}
		try {
			exitNonQueryOperation(context, result, resultValue);
		} catch (MSystemException e) {
			throw new EvaluationFailedException(e.getMessage() + discarded);
		}
		Log.println(name + " finished.");
	}

	/**
	 * Resets the system to its initial state.
	 */
	public void reset() {
		init();
		fConstantValues.clear();
	}

	/** Values of the model constants. Empty until {@link #setConstantValues(Map)} succeeds. */
	private final Map<String, Value> fConstantValues = new HashMap<>();

	public boolean hasConstantValues() {
		return !fConstantValues.isEmpty();
	}

	/** @return the value of constant <code>name</code>, or <code>null</code> if it has none. */
	public Value constantValue(String name) {
		return fConstantValues.get(name);
	}

	/**
	 * Gives every model constant its value, once, in the empty state, and
	 * checks the assumptions. On any error no value is kept.
	 */
	public void setConstantValues(Map<String, Value> values) throws MSystemException {
		Map<String, Type> decl = fModel.constants();
		if (decl.isEmpty())
			throw new MSystemException("The model declares no constants.");
		if (!fConstantValues.isEmpty())
			throw new MSystemException("The constants already have values. Use `reset' to give new values.");
		if (!state().allObjects().isEmpty() || !state().allLinks().isEmpty())
			throw new MSystemException("Constants can only be given values in the empty state.");
		for (String name : values.keySet()) {
			if (!decl.containsKey(name))
				throw new MSystemException("`" + name + "' is not a constant of the model.");
		}
		for (Map.Entry<String, Type> c : decl.entrySet()) {
			Value v = values.get(c.getKey());
			if (v == null)
				throw new MSystemException("No value for constant `" + c.getKey() + "'.");
			if (v.isUndefined())
				throw new MSystemException("The value of constant `" + c.getKey() + "' is undefined.");
			if (!v.type().conformsTo(c.getValue()))
				throw new MSystemException("The value of constant `" + c.getKey() + "' has type `" + v.type()
						+ "', expected `" + c.getValue() + "'.");
		}
		fConstantValues.putAll(values);
		for (Map.Entry<String, org.tzi.use.uml.ocl.expr.Expression> a : fModel.assumptions().entrySet()) {
			Value r;
			try {
				r = new Evaluator().eval(a.getValue(), state(), new VarBindings());
			} catch (RuntimeException ex) {
				fConstantValues.clear();
				throw new MSystemException("Assumption `" + a.getKey() + "' cannot be evaluated: " + ex.getMessage());
			}
			if (!(r instanceof BooleanValue b && b.isTrue())) {
				fConstantValues.clear();
				throw new MSystemException("Assumption `" + a.getKey() + "' is "
						+ (r.isUndefined() ? "undefined" : "false") + ": " + a.getValue());
			}
		}
	}

	/**
	 * Returns the current system state.
	 */
	public MSystemState state() {
		return fCurrentState;
	}

	/**
	 * Returns the system's model.
	 */
	public MModel model() {
		return fModel;
	}

	/**
	 * Returns the system's instance generator.
	 */
	public GGenerator generator() {
		return fGenerator;
	}

	public VarBindings varBindings() {
		return fVariableEnvironment.constructVarBindings();
	}

	public VariableEnvironment getVariableEnvironment() {
		return fVariableEnvironment;
	}

	/**
	 * @return
	 */
	public boolean isExecutingStatement() {
		return !this.fCurrentlyEvaluatedStatements.isEmpty();
	}

	/**
	 * <p>The event bus of the system.
	 * It is used to provide fine grained event
	 * notifications during execution.</p>
	 * 
	 * <p>All raised events are in the
	 * package {@link org.tzi.use.uml.sys.events}.</p>
	 * 
	 * <p>The documentation of the used event bus can
	 * be found <a href="http://code.google.com/p/guava-libraries/wiki/EventBusExplained">here</a>.</p>
	 *
	 * @return The {@code EventBus} for the system.
	 */
	public EventBus getEventBus() {
		return this.eventBus;
	}

	/**
	 * The current execution context, e.g., UNDO
	 * @return the executionContext
	 */
	public EventContext getExecutionContext() {
		return executionContext;
	}
	
	public void registerPPCHandlerOverride(PPCHandler ppcHandlerOverride) {
		fPPCHandlerOverride = ppcHandlerOverride;
	}

	/**
	 * Registers a new element, that needs to be updated on changes of derived
	 * elements. If this is the first element, the derived elements of the
	 * system are recalculated.
	 */
	public synchronized void registerRequiresAllDerivedValues() {
		deriveUpdatableElementCount++;
		if (deriveUpdatableElementCount == 1) {
			fCurrentState.updateDerivedValues();
		}
	}

	/**
	 * Unregisters an element, that needs to be updated on changed of derived
	 * elements.
	 */
	public synchronized void unregisterRequiresAllDerivedValues() {
		deriveUpdatableElementCount--;
	}

	/**
	 * @return true, if elements exists, that need to be updated, false
	 *         otherwise
	 */
	public synchronized boolean isImmediatlyCalculateDerivedValues() {
		return deriveUpdatableElementCount > 0;
	}

	public UniqueNameGenerator getUniqueNameGenerator() {
		return this.fUniqueNameGenerator;
	}

	/**
	 * Creates and adds a new object to the system. The name of the object may
	 * be null in which case a unique name is automatically generated.
	 * 
	 * @return the created object.
	 */
	MObject createObject(MClass cls, String name) throws MSystemException {
		if (cls.isAbstract())
			throw new MSystemException("The abstract class `" + cls.name() + "' cannot be instantiated.");

		// create new object and initial state
		if (name == null) {
			name = uniqueObjectNameForClass(cls.name());
		} else if (fObjects.containsKey(name))
			throw new MSystemException("An object with name `" + name + "' already exists.");

		MObject obj = new MObjectImpl(cls, name);
		
		addObject(obj);
		return obj;
	}

	void addObject(MObject obj) {
		fObjects.put(obj.name(), obj);
	}

	void deleteObject(MObject obj) {
		fObjects.remove(obj.name());
	}

	public void loadInvariants(InputStream in, String inputName, boolean doEcho, PrintWriter out) {
		Collection<MClassInvariant> invs = ASSLCompiler
				.compileInvariants(fModel, in, inputName,
						out);

		if(invs != null){
			for(Iterator<MClassInvariant> it = invs.iterator(); it.hasNext();){
				MClassInvariant inv = it.next();
				try {
					fModel.addClassInvariant(inv);
				} catch (MInvalidModelException e) {
					it.remove();
					out.println(e.getMessage());
				}
			}
			
			if(!invs.isEmpty()){
				fireClassInvariantsLoadedEvent(invs);
			}
			
			if (doEcho) {
				out.println("Added invariants:");
				
				if (invs.isEmpty()) {
					out.println("(none)");
				} else {
					for (MClassInvariant inv : invs) {
						out.println(inv.toString());
					}
				}
			}
		}
	}
	
	public void unloadInvariants(Set<String> invNames, PrintWriter out) {
		Collection<MClassInvariant> invs = new LinkedList<>();
		for(String name : invNames){
			MClassInvariant inv = fModel.removeClassInvariant(name);
			if(inv == null){
				out.println("Invariant " + StringUtil.inQuotes(name)
						+ " does not exist or is an invariant of the original model. Ignoring.");
			} else {
				invs.add(inv);
			}
		}

		if(!invs.isEmpty()){
			fireClassInvariantsUnloadedEvent(invs);
		}
	}
	
	/**
	 * @see #setClassInvariantFlags(MClassInvariant, Boolean, Boolean)
	 * @param disabled May be {@code null} for no change.
	 * @param negated May be {@code null} for no change.
	 */
	public void setClassInvariantFlags(Collection<MClassInvariant> invs, Boolean disabled, Boolean negated) {
		for (MClassInvariant inv : invs) {
			setClassInvariantFlags(inv, disabled, negated);
		}
	}

	/**
	 * @param inv invariant to set flags
	 * @param active State if invariant is active. May be {@code null} for no change.
	 * @param negated State if invariant is negated. May be {@code null} for no change.
	 */
	public void setClassInvariantFlags(MClassInvariant inv, Boolean active, Boolean negated) {
		if (active != null){
			inv.setActive(active);
			fireClassInvariantChangeEvent(inv, active ? InvariantStateChange.ACTIVATED : InvariantStateChange.DEACTIVATED);
		}
		if (negated != null){
			inv.setNegated(negated);
			fireClassInvariantChangeEvent(inv, negated ? InvariantStateChange.NEGATED : InvariantStateChange.DENEGATED);
		}
	}
	
	/**
	 * Evaluates all pre conditions of a called operation.
	 * 
	 * @param operationCall The operation call to check the pre conditions for.
	 * @throws MSystemException If a precondition cannot be evaluated.
	 */
	private void evaluatePreConditions(EvalContext ctx, MOperationCall operationCall) throws MSystemException {

		List<MPrePostCondition> preConditions = operationCall.getOperation().preConditions();

		if (preConditions.isEmpty()) {
			// Performance improvement...
			operationCall.setPreConditionsCheckResult(Collections.emptyMap());
			return;
		}
		
		Map<MPrePostCondition, Boolean> results = new LinkedHashMap<>(preConditions.size());
		operationCall.setPreConditionsCheckResult(results);

		for (MPrePostCondition preCondition : preConditions) {
			Evaluator oclEvaluator = new Evaluator();

			VarBindings b;
			if (!(operationCall.getOperation().isConstructor()) && operationCall.requiresVariableFrameInEnvironment()) {
				b = fVariableEnvironment.constructVarBindings();
			} else {
				b = ctx.varBindings();
			}

			Value evalResult;
			try {
				evalResult = oclEvaluator.eval(preCondition.expression(), ctx.postState(), b);
			} catch (MultiplicityViolationException e) {
				throw refusal("Precondition", preCondition, operationCall, "cannot be evaluated: " + e.getMessage());
			}

			boolean conditionPassed = (evalResult.isDefined()
					&& evalResult.type().isTypeOfBoolean() && ((BooleanValue) evalResult)
					.isTrue());

			results.put(preCondition, conditionPassed);
		}
	}

	/**
	 * Evaluates all post conditions of the given operation call and stores
	 * their result inside the operation call object.
	 * 
	 * @param operationCall The operation call to validate the post conditions
	 *            for. Also used to store the post condition results.
	 * @throws MSystemException If a postcondition of a query cannot be evaluated.
	 */
	private void evaluatePostConditions(EvalContext ctx, MOperationCall operationCall) throws MSystemException {

		List<MPrePostCondition> postConditions = operationCall.getOperation().postConditions();

		if (postConditions.isEmpty()) {
			// Performance improvement...
			operationCall.setPostConditionsCheckResult(Collections.emptyMap());
			return;
		}
		
		LinkedHashMap<MPrePostCondition, Boolean> results = new LinkedHashMap<>(postConditions.size());

		VarBindings b = (operationCall.requiresVariableFrameInEnvironment() ? fVariableEnvironment.constructVarBindings() : new VarBindings(ctx.varBindings()));

		if (!operationCall.requiresVariableFrameInEnvironment() && operationCall.getResultValue() != null) {
			b.push("result", operationCall.getResultValue());
		}

		operationCall.setVarBindings(b);
		boolean conditionPassed;

		for (MPrePostCondition postCondition : postConditions) {
			Evaluator oclEvaluator = new Evaluator();

			try {
				Value evalResult = oclEvaluator.eval(postCondition.expression(), operationCall.getPreState(), ctx.postState(), operationCall.getVarBindings());

				conditionPassed = (evalResult.isDefined()
						&& evalResult.type().isTypeOfBoolean() && ((BooleanValue) evalResult)
						.isTrue());
			} catch (MultiplicityViolationException e) {
				if (!operationCall.requiresVariableFrameInEnvironment()) {
					throw refusal("Postcondition", postCondition, operationCall, "cannot be evaluated: " + e.getMessage());
				}
				conditionPassed = false;
			}
			results.put(postCondition, conditionPassed);
		}

		operationCall.setPostConditionsCheckResult(results);
	}

	private MSystemException refusal(String kind, MPrePostCondition condition, MOperationCall operationCall, String reason) {
		String message = kind + " " + inQuotes(condition.name()) + " of operation call " + inQuotes(operationCall) + " " + reason;
		if (fTrial) {
			fTrialRefusal = message;
		}
		return new MSystemException(message);
	}

	/**
	 * Returns the current operation call, if any.
	 * 
	 * @return The current operation call oder <code>null</code> if no operation
	 *         is called.
	 */
	public MOperationCall getCurrentOperation() {
		return fCallStack.peek();
	}

	/**
	 * Enters a query operation. The following checks a performed:
	 * <ul>
	 * <li>Parameter validity</li>
	 * <li>Validity of pre conditions</li>
	 * </ul>
	 * The operation call is pushed onto the call stack. It is taken off if the
	 * call is not entered.
	 * 
	 * @param ctx
	 * @param operationCall
	 * @param isOpenter
	 * @throws MSystemException If a precondition is not true or cannot be evaluated.
	 */
	public void enterQueryOperation(EvalContext ctx, MOperationCall operationCall, boolean isOpenter) throws MSystemException {

		assertParametersValid(operationCall);

		fCallStack.push(operationCall);

		try {
			evaluatePreConditions(ctx, operationCall);
			List<MPrePostCondition> failed = operationCall.getFailedPreConditions();
			if (!failed.isEmpty()) {
				throw refusal("Precondition", failed.get(0), operationCall, "does not hold: " + failed.get(0).expression() + ".");
			}
			operationCall.setPreState(ctx.postState());
			operationCall.setEnteredSuccessfully(true);
		} finally {
			if (!operationCall.enteredSuccessfully()) {
				removeFromCallStack(operationCall);
			}
		}
	}

	/**
	 * Takes a call off the call stack, with every call above it. A call above it
	 * is one that a stack overflow kept from its own exit. The calls below it
	 * stay. Does nothing if the call is no longer on the stack.
	 */
	private void removeFromCallStack(MOperationCall operationCall) {
		if (fCallStack.contains(operationCall)) {
			while (fCallStack.pop() != operationCall) { }
		}
	}

	/**
	 * Enters a non query operation. The following checks are done:
	 * <ul>
	 * <li>Validity of parameters</li>
	 * <li>Preconditions</li>
	 * <li>Transitions</li>
	 * </ul>
	 * .
	 * 
	 * @param context
	 * @param result
	 * @param operationCall
	 * @param isOpenter
	 * @throws MSystemException
	 */
	public void enterNonQueryOperation(SoilEvaluationContext context, StatementEvaluationResult result, MOperationCall operationCall, boolean isOpenter)
			throws MSystemException {

		assertParametersValid(operationCall);

		// set up variable environment
		fVariableEnvironment.pushFrame(isOpenter);
		fVariableEnvironment.assign("self", operationCall.getSelf().value());
		for (int i = 0; i < operationCall.getOperation().paramList().size(); ++i) {
			fVariableEnvironment.assign(operationCall.getOperation().paramList().varDecl(i).name(), operationCall.getArguments()[i]);
		}

		if (getCurrentStatement() != null) {
			result.appendEvent(fireOperationEntered(operationCall));
		}

		// Push call stack in case of error to allow
		// it to be shown as invalid in diagrams.
		fCallStack.push(operationCall);

		EvalContext ctx = new EvalContext(fCurrentState, fCurrentState, fVariableEnvironment.constructVarBindings(), null, "");

		try {
			assertPreConditions(ctx, operationCall);

			if (Options.getCheckTransitions())
				calculatePossibleTransition(ctx, operationCall);

			copyPreStateIfNeccessary(operationCall);
			operationCall.setEnteredSuccessfully(true);
		} finally {
			if (!operationCall.enteredSuccessfully()) {
				removeFromCallStack(operationCall);
				if (operationCall.requiresVariableFrameInEnvironment()) {
					fVariableEnvironment.popFrame();
				}
			}
		}
	}

	/**
	 * <p>Exits a query operation, i.e., a query without side effects. Validates
	 * the post conditions of the query expression.</p>
	 * 
	 * <p>In any case, the operation is removed from the call stack.</p>
	 * 
	 * @param ctx The <code>EvalContext</code> the operations is evaluated in.
	 * @param operationCall The call to exit, entered by {@link #enterQueryOperation}.
	 * @throws MSystemException If a postcondition cannot be evaluated.
	 */
	public void exitQueryOperation(EvalContext ctx, MOperationCall operationCall) throws MSystemException {

		if (operationCall.executionHasFailed()) {
			operationCall.setExited(true);
			removeFromCallStack(operationCall);
			return;
		}

		try {
			if (!operationCall.getOperation().postConditions().isEmpty())
				assertPostConditions(ctx, operationCall);

			operationCall.setExitedSuccessfully(true);
		} finally {
			operationCall.setExited(true);
			removeFromCallStack(operationCall);
		}
	}

	/**
	 * Calculates the possible transitions for all state machines of the
	 * receiving instance.
	 * 
	 * @param ctx The current evaluation context.
	 * @param operationCall The operation call to calculate the possible
	 *            transitions for.
	 * @throws MSystemException If no valid transition is found for a state
	 *             machine.
	 */
	private void calculatePossibleTransition(EvalContext ctx, MOperationCall operationCall) throws MSystemException {

		if (ctx == null) {
			VarBindings b = fVariableEnvironment.constructVarBindings();
			ctx = new EvalContext(null, fCurrentState, b, null, "");
		}

		MInstanceState objState = operationCall.getSelf().state(fCurrentState);

		for (MProtocolStateMachineInstance psm : objState.getProtocolStateMachinesInstances()) {
			// Operation is not covered by the state machine
			if (!psm.getProtocolStateMachine().handlesOperation(operationCall.getOperation()))
				continue;
			
			Map<MRegion, Set<MTransition>> possibleTransitions = new LinkedHashMap<>();
			boolean validOperationCall = psm.validOperationCall(ctx, operationCall, possibleTransitions);

			if (!psm.isExecutingTransition() && !validOperationCall) {
				throw new MSystemException("No valid transition available in protocol state machine " + inQuotes(psm) + " for operation call "
						+ operationCall + ".");
			}

			if (psm.isExecutingTransition() && validOperationCall) {
				// TODO: Put output to context
				Log.warn("Warning: The state machine instance " + inQuotes(psm.toString()));
				Log.warn("ignores the possible valid operation call " + inQuotes(operationCall.toString()) + ",");
				Log.warn("because it already executes a transition.");
			}

			if (!psm.isExecutingTransition() && !possibleTransitions.isEmpty()) {
				operationCall.putPossibleTransitions(psm, possibleTransitions);
				psm.setExecutingTransition(true);
			}
		}

		PPCHandler ppcHandler = determinePPCHandler(operationCall);

		try {
			ppcHandler.handleTransitionsPre(this, operationCall);
		} catch (PreConditionCheckFailedException e) {
			throw new MSystemException(e.getMessage(), e);
		}
	}

	/**
	 * Exits an operation with side effects.
	 * 
	 * @param context
	 * @param result
	 * @param resultValue
	 * @return
	 * @throws MSystemException
	 */
	public MOperationCall exitNonQueryOperation(SoilEvaluationContext context, StatementEvaluationResult result, Value resultValue) throws MSystemException {

		MOperationCall operationCall = getCurrentOperation();
		if (operationCall == null) {
			throw new MSystemException("Call stack is empty.");
		}

		if (operationCall.executionHasFailed()) {
			exitCurrentNonQueryOperation(context, result);
			return operationCall;
		}

		assertResultValueValid(resultValue, operationCall.getOperation());

		try {
			if (resultValue != null)
				operationCall.setResultValue(resultValue);

			EvalContext ctx = new EvalContext(operationCall.getPreState(), fCurrentState, fVariableEnvironment.constructVarBindings(), null, "");
			assertPostConditions(ctx, operationCall);

			if (Options.getCheckTransitions())
				doTransition(result, ctx, operationCall);

			operationCall.setExitedSuccessfully(true);

			return operationCall;
		} finally {
			exitCurrentNonQueryOperation(context, result);
		}
	}

	/**
	 * Executes a transition for all state machines if possible.
	 * 
	 * @throws MSystemException If no valid transition exits in a state machine.
	 */
	private void doTransition(StatementEvaluationResult result, EvalContext ctx, MOperationCall operationCall) throws MSystemException {
		if (!operationCall.hasPossibleTransitions())
			return;

		MInstanceState objState = operationCall.getSelf().state(fCurrentState);

		if (ctx == null) {
			VarBindings b = fVariableEnvironment.constructVarBindings();
			ctx = new EvalContext(operationCall.getPreState(), fCurrentState, b, null, "");
		}

		List<TransitionResult> toExecute = new LinkedList<>();

		for (MProtocolStateMachineInstance psm : objState.getProtocolStateMachinesInstances()) {
			Map<MRegion, Set<MTransition>> possibleTransitions = operationCall.getPossibleTransitions(psm);

			// This state machine might not be related to the call
			if (possibleTransitions == null)
				continue;

			Map<MTransition, TransitionResult> results = new HashMap<>();

			boolean allRegionsValid = true;

			for (Map.Entry<MRegion, Set<MTransition>> entry : possibleTransitions.entrySet()) {
				// No transition in this region
				// FIXME: Check semantics of regions
				if (entry.getValue().isEmpty())
					continue;

				int numValidTransitions = 0;
				for (MTransition t : entry.getValue()) {
					TransitionResult r = psm.evaluateTransition(t, ctx, operationCall);
					if (r.wasSuccessfull()) {
						numValidTransitions++;
						toExecute.add(r);
					}
					results.put(t, r);
				}

				allRegionsValid = allRegionsValid && (numValidTransitions == 1);
			}

			if (allRegionsValid) {
				for (TransitionResult r : toExecute) {
					psm.doTransition(r.getTransition());
					operationCall.addExecutedTransition(psm, r.getTransition());
					result.appendEvent(fireTransition(operationCall.getSelf(), psm.getProtocolStateMachine(), r.getTransition()));
					state().updateDerivedValues(result.getStateDifference());
				}
				psm.setExecutingTransition(false);
			} else {
				throw new MSystemException("No valid transition after operation call " + inQuotes(operationCall) + " for protocol state machine "
						+ inQuotes(psm) + ". Possible transitions:\n" + StringUtil.fmtSeq(results.values(), "\n"));
			}
		}
	}

	/**
	 * @param result 
	 * @param psmI
	 * @param t
	 */
	public void revertTransition(StatementEvaluationResult result, MProtocolStateMachineInstance psmI, MTransition t) {
		psmI.revertTransition(t);
		result.appendEvent(fireTransition(psmI.getObject(), psmI.getProtocolStateMachine(), t));
		state().updateDerivedValues(result.getStateDifference());
	}
	
	/**
	 * Tries to determine the states of the state machines
	 * for the defined objects by evaluating the state invariants
	 * of each object and the corresponding state machines.
	 */
	public void determineStates(PrintWriter out) {
		for (MObject o : this.state().allObjects()) {
			if (o.cls().getAllOwnedProtocolStateMachines().isEmpty()) continue;
			
			for (MProtocolStateMachineInstance psmI : o.state(this.state()).getProtocolStateMachinesInstances()) {
				psmI.determineState(this.state(), out);
				fireTransition(o, psmI.getProtocolStateMachine(), null);
				state().updateDerivedValues();
			}
		}
		
		out.println("State determination finished.");
	}
	
	/**
	 * Evaluate and check all preconditions of an operation call. If any is not
	 * fulfilled, an exception is raised. Before the exception is raised, the
	 * PPC handler (if any) is invoked.
	 *
	 * @param ctx
	 * @param operationCall
	 * @throws MSystemException
	 */
	private void assertPreConditions(EvalContext ctx, MOperationCall operationCall) throws MSystemException {

		evaluatePreConditions(ctx, operationCall);

		if (operationCall.getPreConditionEvaluationResults().isEmpty())
			return;

		PPCHandler ppcHandler = determinePPCHandler(operationCall);

		try {
			ppcHandler.handlePreConditions(this, operationCall);
		} catch (PreConditionCheckFailedException e) {
			throw new MSystemException(e.getMessage(), e);
		}
	}

	private PPCHandler determinePPCHandler(MOperationCall operationCall) {
		// make sure we have a ppc handler
		PPCHandler ppcHandler;
		if (fPPCHandlerOverride != null) {
			ppcHandler = fPPCHandlerOverride;
		} else if (operationCall.hasPreferredPPCHandler()) {
			ppcHandler = operationCall.getPreferredPPCHandler();
		} else {
			ppcHandler = operationCall.getDefaultPPCHandler();
		}
		return ppcHandler;
	}

	/**
	 * Creates a copy of the current system state, if there are any
	 * postconditions for this operation or if currently a test suite is
	 * executed.
	 * 
	 * @param operationCall
	 */
	private void copyPreStateIfNeccessary(MOperationCall operationCall) {
		// if the post conditions of this operations require a pre state
		// require a state copy, create it
		if (isRunningTestSuite || operationCall.hasPostConditions() && operationCall.getOperation().postConditionsRequirePreState()
				|| operationCall.getSelf().cls().hasStateMachineWhichHandles(operationCall)) {

			operationCall.setPreState(new MSystemState(fUniqueNameGenerator.generate("state#"), fCurrentState));
		} else {
			operationCall.setPreState(fCurrentState);
		}
	}

	/**
	 * Assert that the actual parameter values in this opcall are consistent
	 * with the operation.
	 * 
	 * @param operationCall
	 * @throws MSystemException
	 */
	private void assertParametersValid(MOperationCall operationCall) throws MSystemException {
		if (operationCall.getArguments().length != operationCall.getOperation().paramList().size()) {
			throw new MSystemException("Number of arguments does not match declaration of " + " operation "
					+ StringUtil.inQuotes(operationCall.getOperation().name()) + " in class " + StringUtil.inQuotes(operationCall.getSelf().cls().name())
					+ ". Expected " + operationCall.getOperation().paramList().size() + " arguments" + ((operationCall.getArguments().length == 1) ? "" : "s")
					+ ", found " + operationCall.getArguments().length + ".");
		}

		for (int i = 0; i < operationCall.getOperation().paramList().size(); ++i) {

			VarDecl parameter = operationCall.getOperation().paramList().varDecl(i);
			Value argument = operationCall.getArguments()[i];

			Type expectedType = parameter.type();
			Type foundType = argument.type();

			if (!foundType.conformsTo(expectedType)) {

				throw new MSystemException("Type mismatch in argument " + i + ". Expected type " + StringUtil.inQuotes(expectedType) + ", found "
						+ StringUtil.inQuotes(foundType) + ".");
			}
		}
	}

	/**
	 * Assert that the result value of this operation call is consistent with
	 * the operation.
	 * 
	 * @param resultValue
	 * @param operation
	 * @throws MSystemException
	 */
	private void assertResultValueValid(Value resultValue, MOperation operation) throws MSystemException {
		if (operation.hasResultType()) {
			if (resultValue == null) {
				throw new MSystemException("Result value of type " + inQuotes(operation.resultType()) + " required on exit of operation " + inQuotes(operation)
						+ ".");

				// result value has incompatible type
			} else if (!resultValue.type().conformsTo(operation.resultType())) {
				throw new MSystemException("Result value type " + inQuotes(resultValue.type()) + " does not match operation result type "
						+ inQuotes(operation.resultType()) + ".");
				// result value is of correct type
			}
			// operation has no return value
		} else {
			// redundant result value, just give a warning
			if (resultValue != null) {
				Log.out().println(
						"Warning: Result value " + inQuotes(resultValue) + " is ignored, since operation " + inQuotes(operation)
								+ " is not defined to return a value.");
			}
		}
	}

	/**
	 * Evaluate and check all postconditions of an operation call. If any is not
	 * fulfilled, an exception is raised. Before the exception is raised, the
	 * PPC handler (if any) is invoked.
	 * 
	 * @param operationCall
	 * @throws MSystemException
	 */
	private void assertPostConditions(EvalContext ctx, MOperationCall operationCall) throws MSystemException {
		evaluatePostConditions(ctx, operationCall);

		if (operationCall.getPostConditionEvaluationResults().isEmpty())
			return;

		PPCHandler ppcHandler = determinePPCHandler(operationCall);
		try {
			ppcHandler.handlePostConditions(this, operationCall);
		} catch (PostConditionCheckFailedException e) {
			throw (new MSystemException(e.getMessage()));
		}
	}

	/**
	 * Exits the current non query operation, by setting the current operation
	 * call to exited, removing the operation call from the call stack and
	 * popping the current frame. Further, an operation exit event is added to
	 * the events of <code>result</code>.
	 */
	public void exitCurrentNonQueryOperation(SoilEvaluationContext context, StatementEvaluationResult result) {
		MOperationCall currentOperation = getCurrentOperation();
		if (currentOperation == null)
			throw new RuntimeException("Cannot exit without a current operation!");
		currentOperation.setExited(true);
		fCallStack.pop();
		MStatement currentStatement = getCurrentStatement();
		if (currentStatement != null) {
			result.appendEvent(fireOperationExited(currentOperation));
		}
		fVariableEnvironment.popFrame();
	}

	/**
	 * Returns a unique name that can be used for a new object of the given
	 * class.
	 */
	public String uniqueObjectNameForClass(String clsName) {
		return fUniqueNameGenerator.generate(clsName);
	}

	/**
	 * Creates an object in the current system state, captures additional
	 * information about the execution.
	 * 
	 * @param objectClass
	 * @param objectName
	 * @throws MSystemException
	 */
	public MObject createObject(StatementEvaluationResult result, MClass objectClass, String objectName) throws MSystemException {

		MObject newObject = fCurrentState.createObject(objectClass, objectName);
		result.getStateDifference().addNewObject(newObject);
		result.prependToInverseStatement(new MObjectDestructionStatement(newObject.value()));

		result.appendEvent(fireObjectCreated(newObject));
		
		state().updateDerivedValues(result.getStateDifference());

		return newObject;
	}

	/**
	 * Destroys an object in the current system state and keeps track of the
	 * changes.
	 * 
	 * @throws MSystemException
	 */
	public void destroyObject(StatementEvaluationResult result, MObject object) throws MSystemException {

		// we cannot destroy an object with an active operation. we need to
		// check whether this object, or any of the link objects possibly
		// connected to this object have an active operation
		Set<MObject> objectsAffectedByDeletion = fCurrentState.getObjectsAffectedByDestruction(object);

		for (MObject affectedObject : objectsAffectedByDeletion) {
			if (hasActiveOperation(affectedObject)) {
				throw new MSystemException("Object " + StringUtil.inQuotes(affectedObject) + " has an active operation and thus cannot be deleted.");
			}
		}

		// .deleteObject() also takes care of the links this
		// object has been participating in
		DeleteObjectResult deleteResult = fCurrentState.deleteObject(object);
		result.getStateDifference().addDeleteResult(deleteResult);

		Map<MObject, List<String>> undefinedTopLevelReferences = new HashMap<>();

		for (MObject destroyedObject : deleteResult.getRemovedObjects()) {
			List<String> topLevelReferences = fVariableEnvironment.getTopLevelReferencesTo(destroyedObject);

			if (!topLevelReferences.isEmpty()) {
				undefinedTopLevelReferences.put(destroyedObject, topLevelReferences);
			}

			fVariableEnvironment.undefineReferencesTo(destroyedObject);
		}

		result.prependToInverseStatement(new MObjectRestorationStatement(deleteResult, undefinedTopLevelReferences));

		result.appendEvent(fireObjectDestroyed(object));
		if (object instanceof MLink) {
			MLink link = (MLink) object;
			result.appendEvent(fireLinkDeleted(link));
		}

		Set<MLink> deletedLinks = new HashSet<>(deleteResult.getRemovedLinks());
		Set<MObject> deletedObjects = new HashSet<>(deleteResult.getRemovedObjects());

		deletedLinks.remove(object);
		deletedObjects.remove(object);

		for (MObject o : deletedObjects) {
			if (o instanceof MLink) {
				deletedLinks.add((MLink) o);
			}
		}

		deletedObjects.removeAll(deletedLinks);

		for (MLink l : deletedLinks) {
			result.appendEvent(fireLinkDeleted(l));
		}

		for (MObject o : deletedObjects) {
			result.appendEvent(fireObjectDestroyed(o));
		}

		state().updateDerivedValues(result.getStateDifference());
	}

	/**
	 * Inserts a link between objects to the current state and keeps track of
	 * the changes.
	 * 
	 * @param association
	 * @param participants
	 * @param qualifierValues
	 * @throws MSystemException
	 */
	public MLink createLink(StatementEvaluationResult result, MAssociation association, List<MObject> participants, List<List<Value>> qualifierValues)
			throws MSystemException {

		MLink newLink = fCurrentState.createLink(association, participants, qualifierValues);

		result.getStateDifference().addNewLink(newLink);

		List<MRValue> wrappedParticipants = new ArrayList<>(participants.size());

		for (MObject participant : participants) {
			wrappedParticipants.add(new MRValueExpression(participant));
		}

		List<List<MRValue>> wrappedQualifier = new LinkedList<>();

		for (List<Value> qValues : qualifierValues) {
			List<MRValue> wrappedQValues;
			if (qValues.isEmpty()) {
				wrappedQValues = Collections.emptyList();
			} else {
				wrappedQValues = new LinkedList<>();
				for (Value qValue : qValues) {
					wrappedQValues.add(new MRValueExpression(qValue));
				}
			}
			wrappedQualifier.add(wrappedQValues);
		}

		result.prependToInverseStatement(new MLinkDeletionStatement(association, wrappedParticipants, wrappedQualifier));
		result.appendEvent(fireLinkInserted(newLink));

		state().updateDerivedValues(result.getStateDifference());

		return newLink;
	}

	/**
	 * Deletes a link in the current system state and keeps track of the
	 * changes.
	 * 
	 * @param association
	 * @param participants
	 * @throws MSystemException
	 */
	public void deleteLink(StatementEvaluationResult result, MAssociation association, List<MObject> participants, List<List<Value>> qualifierValues)
			throws MSystemException {

		// we need to find out if this is actually a link object, since we need
		// to call destroyObject in that case to get the correct undo
		// statement
		MLink link = fCurrentState.linkBetweenObjects(association, participants, qualifierValues);

		if (link == null) {
			throw new MSystemException("Link `" + association.name() + "' between ("
					+ StringUtil.fmtSeqWithSubSeq(participants, ",", qualifierValues, ",", "{", "}") + ") does not exist.");
		}

		if (link instanceof MLinkObject) {
			destroyObject(result, (MLinkObject) link);
			return;
		}

		result.getStateDifference().addDeleteResult(fCurrentState.deleteLink(link));

		List<MRValue> wrappedParticipants = new ArrayList<>(participants.size());

		for (MObject participant : participants) {
			wrappedParticipants.add(new MRValueExpression(participant));
		}

		List<List<MRValue>> wrappedQualifier;
		if (qualifierValues == null || qualifierValues.isEmpty()) {
			wrappedQualifier = Collections.emptyList();
		} else {
			wrappedQualifier = new ArrayList<>(qualifierValues.size());

			for (List<Value> endQualifier : qualifierValues) {
				List<MRValue> endQualifierValues;

				if (endQualifier == null || endQualifier.isEmpty()) {
					endQualifierValues = Collections.emptyList();
				} else {
					endQualifierValues = new ArrayList<>();
					for (Value v : endQualifier) {
						endQualifierValues.add(new MRValueExpression(v));
					}
				}

				wrappedQualifier.add(endQualifierValues);
			}
		}
		result.prependToInverseStatement(new MLinkInsertionStatement(association, wrappedParticipants, wrappedQualifier));

		state().updateDerivedValues(result.getStateDifference());
		
		LinkDeletedEvent e = new LinkDeletedEvent(executionContext, link);
		result.appendEvent(e);
		
		getEventBus().post(e);
	}

	/**
	 * Creates a link object in the current system state and keeps track of the
	 * changes.
	 * 
	 * @param associationClass
	 * @param linkObjectName
	 * @param participants
	 * @return
	 * @throws MSystemException
	 */
	public MLinkObject createLinkObject(StatementEvaluationResult result, MAssociationClass associationClass, String linkObjectName,
			List<MObject> participants, List<List<Value>> qualifierValues) throws MSystemException {

		MLinkObject newLinkObject;
		newLinkObject = fCurrentState.createLinkObject(associationClass, linkObjectName, participants, qualifierValues);

		result.getStateDifference().addNewLinkObject(newLinkObject);
		result.prependToInverseStatement(new MObjectDestructionStatement(newLinkObject.value()));

		result.appendEvent(fireObjectCreated(newLinkObject));
		result.appendEvent(fireLinkInserted(newLinkObject));
		
		state().updateDerivedValues(result.getStateDifference());

		return newLinkObject;
	}

	/**
	 * Assigns an attribute value of an object in the current system state and
	 * keeps track of the changes.
	 * 
	 * @param object
	 * @param attribute
	 * @param value
	 * @throws MSystemException
	 */
	public void assignAttribute(StatementEvaluationResult result, MObject object, MAttribute attribute, Value value) throws MSystemException {

		Value oldValue;

		try {
			oldValue = object.state(fCurrentState).attributeValue(attribute);
			object.state(fCurrentState).setAttributeValue(attribute, value);
		} catch (IllegalArgumentException e) {
			throw new MSystemException(e.getMessage());
		}

		result.getStateDifference().addModifiedObject(object);

		result.prependToInverseStatement(new MAttributeAssignmentStatement(object, attribute, oldValue));

		result.appendEvent(fireAttributeAssigned(object, attribute, value));

		state().updateDerivedValues(result.getStateDifference());
	}

	/**
	 * Assigns the <code>value</code> to the variable named
	 * <code>variableName</code> and constructs an inverse statement (
	 * {@link MVariableAssignmentStatement} or
	 * {@link MVariableDestructionStatement}) and prepends it to the provided
	 * <code>result</code>.
	 * 
	 * @param result The statement evaluation result to prepend the inverse
	 *            statements to.
	 * @param variableName The variable name to set the new value for.
	 * @param value The new value of the variable.
	 */
	public void assignVariable(StatementEvaluationResult result, String variableName, Value value) {

		Value oldValue = fVariableEnvironment.lookUp(variableName);

		if (oldValue != null) {
			result.prependToInverseStatement(new MVariableAssignmentStatement(variableName, oldValue));
		} else {
			result.prependToInverseStatement(new MVariableDestructionStatement(variableName));
		}

		fVariableEnvironment.assign(variableName, value);
	}

	/**
	 * Executes a statement using the current system state and stores the result
	 * on the undo stack. If the execution fails, the effects of the statement
	 * are reverted. Update listeners are notified and the result is stored.
	 * <p>A SOIL while loop can be cancelled by interrupting the thread executing
	 * this method, for example with
	 * {@link java.util.concurrent.Future#cancel(boolean) Future.cancel(true)}
	 * after a timeout. Interruption is checked between loop iterations, so it
	 * does not abort a condition or body that is already executing. Cancellation
	 * is reported as an {@link MSystemException}; changes are undone.</p>
	 *
	 * @param statement The statement to execute.
	 *
	 * @throws MSystemException if the execution fails or is cancelled. The effects of the statement are reverted.
	 */
	public StatementEvaluationResult execute(MStatement statement) throws MSystemException {
		return execute(statement, true, true, true);
	}

	/**
	 * Executes a statement using the current system state and stores the result
	 * on the undo stack. If the execution fails, the effects of the statement
	 * are reverted.
	 * <p>A SOIL while loop can be cancelled by interrupting the thread executing
	 * this method, for example with
	 * {@link java.util.concurrent.Future#cancel(boolean) Future.cancel(true)}
	 * after a timeout. Interruption is checked between loop iterations, so it
	 * does not abort a condition or body that is already executing. Cancellation
	 * is reported as an {@link MSystemException}; changes are undone.</p>
	 * @param statement The statement to execute.
	 * @param notifyUpdateStateListeners If <code>true</code> the registered
	 *            system state listeners are notified after the successful
	 *            execution.
	 * @throws MSystemException if the execution fails or is cancelled. The effects of the statement are reverted.
	 */
	public StatementEvaluationResult execute(MStatement statement, boolean notifyUpdateStateListeners) throws MSystemException {

		return execute(statement, true, true, notifyUpdateStateListeners);
	}

	/**
	 * Executes a statement using the current system state. The redo stack is
	 * cleared beforehand.
	 * A SOIL while loop can be cancelled by interrupting the thread executing
	 * this method, for example with
	 * {@link java.util.concurrent.Future#cancel(boolean) Future.cancel(true)}
	 * after a timeout. Interruption is checked between loop iterations, so it
	 * does not abort a condition or body that is already executing. Cancellation
	 * is reported as an {@link MSystemException}; changes are undone only if
	 * <code>undoOnFailure</code> is true.
	 * 
	 * @param statement The statement to execute.
	 * @param undoOnFailure If <code>true</code>, a failure during the execution
	 *            leads to an undo of all effects of this statement and its
	 *            substatements.
	 * @param storeResult If <code>true</code> the result is stored on statement
	 *            execution stack. If a result is stored, it can be undone.
	 * @param notifyUpdateStateListeners If <code>true</code> the registered
	 *            system state listeners are notified after the successful
	 *            execution.
	 * @return
	 * @throws MSystemException
	 */
	public StatementEvaluationResult execute(MStatement statement, boolean undoOnFailure, boolean storeResult, boolean notifyUpdateStateListeners)
			throws MSystemException {

		fRedoStack.clear();

        return execute(statement, new SoilEvaluationContext(this), undoOnFailure, storeResult, notifyUpdateStateListeners);
	}

	/**
	 * Executes a statement.
	 * 
	 * @param statement The statement to execute
	 * @param context The evaluation context
	 * @param undoOnFailure Undo the statement on failure in sub-statements
	 * @param storeResult If <code>true</code> the result is stored on statement
	 *            execution stack. If a result is stored, it can be undone.
	 * @param notifyUpdateStateListeners
	 * @throws EvaluationFailedException
	 */
	private StatementEvaluationResult execute(MStatement statement, SoilEvaluationContext context, boolean undoOnFailure, boolean storeResult,
			boolean notifyUpdateStateListeners) throws MSystemException {

		StatementEvaluationResult result = new StatementEvaluationResult(statement);
		RuntimeException crash = null;
		int openCalls = fCallStack.size();

		fCurrentlyEvaluatedStatements.push(result);

		if (context.isUndo()) {
			fUniqueNameGenerator.popState();
			executionContext = EventContext.UNDO;
		} else {
			fUniqueNameGenerator.pushState();
		}

		try {
			statement.execute(context, result);
		} catch (EvaluationFailedException e) {
			result.setException(e);
		} catch (RuntimeException e) {
			crash = e;
			result.setException(new EvaluationFailedException(e));
		}

		// A failed statement leaves open no call that it opened. A call made by a statement has a frame, a query has none.
		while (!result.wasSuccessfull() && fCallStack.size() > openCalls) {
			if (fCallStack.pop().getCallerStatement() != null) {
				fVariableEnvironment.popFrame();
			}
		}

		fCurrentlyEvaluatedStatements.pop();

		if (storeResult) {
			fStatementEvaluationResults.push(result);
		}

		if (result.wasSuccessfull() && notifyUpdateStateListeners) {
			getEventBus().post(new StatementExecutedEvent(executionContext, statement, result.getStateDifference()));
		}

		if (!result.wasSuccessfull()) {
			if (undoOnFailure) {
				if (storeResult)
					fStatementEvaluationResults.pop();
				SoilEvaluationContext ctx = new SoilEvaluationContext(this);
				ctx.setIsUndo(true);
				execute(result.getInverseStatement(), ctx, false, false, notifyUpdateStateListeners);
			}
			if (crash != null) {
				throw crash;
			}

			throw new MSystemException(result.getException().getMessage(), result.getException());
		}

		executionContext = EventContext.NORMAL_EXECUTION;
		return result;
	}

	/**
	 * Undoes the last executed statement.
	 * 
	 * @return
	 * @throws MSystemException
	 */
	public StatementEvaluationResult undoLastStatement() throws MSystemException {

		if (!fBlockedCalls.isEmpty()) {
			throw new MSystemException("Cannot undo while a call is blocked at await.");
		}
		if (fStatementEvaluationResults.isEmpty()) {
			throw new MSystemException("nothing to undo");
		}

		StatementEvaluationResult lastResult = fStatementEvaluationResults.pop();

		MStatement lastStatement = lastResult.getEvaluatedStatement();
		MStatement inverseStatement = lastResult.getInverseStatement();

		fRedoStack.push(lastStatement);

		if (Log.isTracing())
			Log.trace(this, "undoing a statement");

		SoilEvaluationContext context = new SoilEvaluationContext(this);
		context.setIsUndo(true);

        return execute(inverseStatement, context, false, false, true);
	}

	/**
	 * Redoes the last undone statement.
	 * 
	 * @throws MSystemException
	 */
	public StatementEvaluationResult redoStatement() throws MSystemException {

		if (!fBlockedCalls.isEmpty()) {
			throw new MSystemException("Cannot redo while a call is blocked at await.");
		}
		if (fRedoStack.isEmpty()) {
			throw new MSystemException("nothing to redo");
		}

		MStatement redoStatement = fRedoStack.pop();

		if (Log.isTracing())
			Log.trace(this, "redoing a statement");

		SoilEvaluationContext context = new SoilEvaluationContext(this);
		context.setIsRedo(true);

        return execute(redoStatement, context, false, true, true);
	}

	/**
	 * Returns the shell command of the last executed statement.
	 * 
	 * @return
	 */
	public String getUndoDescription() {
		if (fStatementEvaluationResults.isEmpty()) {
			return null;
		} else {
			StatementEvaluationResult lastResult = fStatementEvaluationResults.peek();

			MStatement lastEvaluatedStatement = lastResult.getEvaluatedStatement();

			return lastEvaluatedStatement.getShellCommand();
		}
	}

	public MStatement nextToRedo() {
		return fRedoStack.peek();
	}

	public void setLastOperationCall(MOperationCall lastCall) {
		this.lastOperationCall = lastCall;
	}

	public MOperationCall getLastOperationCall() {
		return lastOperationCall;
	}

	public boolean isRunningTestSuite() {
		return isRunningTestSuite;
	}

	public void setRunningTestSuite(boolean isRunningTestSuite) {
		this.isRunningTestSuite = isRunningTestSuite;
	}

	/**
	 * Returns the shell command of the last undone statement.
	 * 
	 * @return
	 */
	public String getRedoDescription() {

		if (fRedoStack.isEmpty()) {
			return null;
		}

		return fRedoStack.peek().getShellCommand();
	}

	/**
	 * Writes all shell commands of the executed statements of the current
	 * system to <code>out</code>.
	 * 
	 * @param out The <code>PrintWriter</code> to write to.
	 */
	public void writeSoilStatements(PrintWriter out) {
		List<MStatement> statements = new ArrayList<>(fWrittenHistory);
		statements.addAll(getEvaluatedStatements());
		for (MStatement statement : statements) {
			out.println(statement instanceof org.tzi.use.uml.sys.soil.MAwaitStatement.Resume
					|| statement instanceof org.tzi.use.uml.sys.soil.MProcessStep ? statement.toString() : statement.getShellCommand());
		}
	}

	/**
	 * Returns the total number of evaluated statements.
	 * 
	 * @return
	 */
	public int numEvaluatedStatements() {
		return fStatementEvaluationResults.size();
	}

	/**
	 * The list of all executed statements.
	 * 
	 * @return
	 */
	public List<MStatement> getEvaluatedStatements() {
		List<MStatement> evaluatedStatements = new ArrayList<>(fStatementEvaluationResults.size());

		for (StatementEvaluationResult result : fStatementEvaluationResults) {
			evaluatedStatements.add(0, result.getEvaluatedStatement());
		}

		return evaluatedStatements;
	}

	/**
	 * Returns the currently executed statement.
	 * 
	 * @return The executed statement.
	 */
	private MStatement getCurrentStatement() {
		return fCurrentlyEvaluatedStatements.peek().getEvaluatedStatement();
	}

	/**
	 * The current call stack of the system.
	 * 
	 * @return The current call stack of the system.
	 */
	public Deque<MOperationCall> getCallStack() {
		return fCallStack;
	}

	/**
	 * Queries the current call stack for an operation call event with
	 * <code>object</code> as the receiving instance.
	 * 
	 * @param object The object to check an active operation call for.
	 * @return <code>true</code> if the provided object has an active operation.
	 */
	public boolean hasActiveOperation(MObject object) {

		for (MOperationCall operationCall : fCallStack) {
			if (operationCall.getSelf() == object) {
				return true;
			}
		}

		return false;
	}

	/**
	 * <p>
	 * Calculates the list of all events which occurred in this system instance.
	 * </p>
	 * <p>
	 * The events are derived from the previously executed statements and the
	 * currently executed statement, if any.
	 * </p>
	 * 
	 * @return A <code>List</code> with all occurred events, derived from the
	 *         executed statements.
	 */
	public List<Event> getAllEvents() {
		List<Event> result = new ArrayList<Event>();

		Iterator<StatementEvaluationResult> it = fStatementEvaluationResults.descendingIterator();
		while (it.hasNext()) {
			result.addAll(it.next().getEvents());
		}

		StatementEvaluationResult currentResult = fCurrentlyEvaluatedStatements.peek();
		if (currentResult != null) {
			result.addAll(currentResult.getEvents());
		}

		return result;
	}

	/**
	 * Starts a new variation in a test case
	 */
	public void beginVariation() {

		// Store current system state on stack
		variationPointsStates.push(this.fCurrentState);
		variationPointsVars.push(this.fVariableEnvironment);

		this.fCurrentState = new MSystemState(new UniqueNameGenerator().generate("variation#"), this.fCurrentState);
		this.fVariableEnvironment = new VariableEnvironment(this.fVariableEnvironment, this.fCurrentState);
	}

	/**
	 * Ends a variation in a test case
	 */
	public void endVariation() throws MSystemException {
		if (variationPointsStates.isEmpty()) {
			throw new MSystemException("No Variation to end!");
		}

		this.fCurrentState = variationPointsStates.pop();
		this.fVariableEnvironment = variationPointsVars.pop();
	}

	/**
	 * @param object
	 */
	ObjectCreatedEvent fireObjectCreated(MObject object) {
		if (object instanceof MLink) return null;
		
		ObjectCreatedEvent objectCreatedEvent = new ObjectCreatedEvent(executionContext, object);
        getEventBus().post(objectCreatedEvent);
        
        return objectCreatedEvent;
	}
	
	/**
	 * @param object
	 * @return
	 */
	ObjectDestroyedEvent fireObjectDestroyed(MObject object) {
		ObjectDestroyedEvent event = new ObjectDestroyedEvent(executionContext, object);
		getEventBus().post(event);
		return event;
	}
		
	LinkDeletedEvent fireLinkDeleted(MLink link) {
		LinkDeletedEvent event = new LinkDeletedEvent(executionContext, link);
		getEventBus().post(event);
		return event;
	}

	/**
	 * @param link
	 */
	LinkInsertedEvent fireLinkInserted(MLink link) {
		LinkInsertedEvent event = new LinkInsertedEvent(executionContext, link);
		getEventBus().post(event);
		return event;
	}
	
	AttributeAssignedEvent fireAttributeAssigned(MObject object, MAttribute attribute,
			Value value) {
		AttributeAssignedEvent e = new AttributeAssignedEvent(executionContext, object, attribute, value);
		getEventBus().post(e);
		return e;
	}

	OperationEnteredEvent fireOperationEntered(MOperationCall operationCall) {
		OperationEnteredEvent e = new OperationEnteredEvent(executionContext, operationCall);
		getEventBus().post(e);
		return e;
	}
	
	OperationExitedEvent fireOperationExited(MOperationCall operationCall) {
		OperationExitedEvent e = new OperationExitedEvent(executionContext, operationCall);
		getEventBus().post(e);
		return e;
	}
	
	TransitionEvent fireTransition(MInstance source, MStateMachine stateMachine, MTransition transition) {
		TransitionEvent e = new TransitionEvent(executionContext, source, stateMachine, transition);
		getEventBus().post(e);
		return e;
	}
	
	ClassInvariantsLoadedEvent fireClassInvariantsLoadedEvent(Collection<MClassInvariant> invariants) {
		ClassInvariantsLoadedEvent e = new ClassInvariantsLoadedEvent(executionContext, invariants);
		getEventBus().post(e);
		return e;
	}
	
	ClassInvariantsUnloadedEvent fireClassInvariantsUnloadedEvent(Collection<MClassInvariant> invariants) {
		ClassInvariantsUnloadedEvent e = new ClassInvariantsUnloadedEvent(executionContext, invariants);
		getEventBus().post(e);
		return e;
	}
	
	ClassInvariantChangedEvent fireClassInvariantChangeEvent(MClassInvariant invariant, InvariantStateChange change){
		ClassInvariantChangedEvent e = new ClassInvariantChangedEvent(executionContext, invariant, change);
		getEventBus().post(e);
		return e;
	}
	
	/**
	 * @param objectState
	 * @throws MSystemException 
	 */
	public void restoreObject(MObjectState objectState) throws MSystemException {
		fCurrentState.restoreObject(objectState);
        fireObjectCreated(objectState.object());
	}

	/**
	 * @param link
	 */
	public void restoreLink(MLink link) {
		fCurrentState.insertLink(link);
        fireLinkInserted(link);
	}
}
