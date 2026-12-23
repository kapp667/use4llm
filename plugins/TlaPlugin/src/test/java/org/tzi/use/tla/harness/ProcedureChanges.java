package org.tzi.use.tla.harness;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.core.Program;

/**
 * The broken variants of the U8 claims. The program change finds the lowered procedures by the name of their record and
 * of its components, so that it compiles on a plugin that has no procedure yet. A spec change edits the generated text
 * by the shape that the spec gives for the call and the return: the pop of the stack, the restore of the frame
 * variables from the popped frame, and the guard on the receiver.
 */
public final class ProcedureChanges {
	private ProcedureChanges() {
	}

	/** Each procedure runs as one atomic step: the steps of its body are merged, so that no other process runs inside a procedure. */
	public static ProgramChange procedureStepsMerged() {
		return new ProgramChange(program -> (Program) IrRewrite.rewrite(program,
				node -> node instanceof Record r && r.getClass().getSimpleName().equals("Procedure") ? merged(r) : node));
	}

	private static Record merged(Record procedure) {
		Ir.Body body = (Ir.Body) IrRewrite.get(procedure, "body");
		List<Ir.Step> steps = body.steps();
		if (steps.size() < 2) {
			return procedure;
		}
		List<Ir.Stmt> stmts = new ArrayList<>();
		for (int i = 0; i < steps.size(); i++) {
			for (Ir.Stmt stmt : steps.get(i).stmts()) {
				boolean fallsThrough = i + 1 < steps.size() && stmt instanceof Ir.Goto jump && jump.target().name().equals(steps.get(i + 1).label().name());
				if (!fallsThrough) {
					stmts.add(stmt);
				}
			}
		}
		Ir.Step first = steps.get(0);
		return with(procedure, "body", new Ir.Body(List.of(new Ir.Step(first.label(), first.await(), stmts))));
	}

	private static Record with(Record record, String component, Object value) {
		try {
			RecordComponent[] components = record.getClass().getRecordComponents();
			Object[] values = new Object[components.length];
			Class<?>[] types = new Class<?>[components.length];
			for (int i = 0; i < components.length; i++) {
				types[i] = components[i].getType();
				values[i] = components[i].getName().equals(component) ? value : components[i].getAccessor().invoke(record);
			}
			var constructor = record.getClass().getDeclaredConstructor(types);
			constructor.setAccessible(true);
			return (Record) constructor.newInstance(values);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** A return leaves the popped frame on the stack: the stack never shrinks. */
	public static SpecChange returnWithoutPop() {
		return new SpecChange(spec -> edit("ReturnWithoutPop", spec, "Tail\\((\\w+_stack)\\[(\\w+)\\]\\)", "$1[$2]"));
	}

	/** A return does not restore the frame variables of the callee from the popped frame: they keep the callee's values. */
	public static SpecChange framesNotRestored() {
		return new SpecChange(spec -> edit("FramesNotRestored", spec,
				"(\\w+)' = \\[\\1 EXCEPT !\\[(\\w+)\\] = Head\\(\\w+_stack\\[\\w+\\]\\)\\.(?!pc\\b)\\w+", "$1' = [$1 EXCEPT ![$2] = $1[$2]"));
	}

	/**
	 * A call does not check its receiver: the process enters the procedure whether or not the receiver is defined. The check
	 * of a call step is the first conjunct of a step that sets the pc to a label and pushes a frame on a stack: it becomes
	 * TRUE, so that the call step runs for an undefined receiver. The checks of other steps stay.
	 */
	public static SpecChange receiverUnguarded() {
		return new SpecChange(spec -> edit("ReceiverUnguarded", spec,
				"Assert\\(\\(\\(\\w+\\[\\w+\\]\\) # Undef\\), \"[^\"\\n]*\"\\)(?= /\\\\ \\(\\(\\w+' = \\[\\w+ EXCEPT !\\[\\w+\\] = \"\\w+\"\\]\\)[^\\n]*?_stack' = \\[\\w+ EXCEPT !\\[\\w+\\] = <<\\[pc)",
				"TRUE"));
	}

	/**
	 * A call pushes a frame whose return point is the end of the process: every return resumes at Done instead of at the
	 * label after the call, so the process stops at its first return. Unlike a return that leaves its frame on the stack,
	 * the run stays one that TLC evaluates for any model.
	 */
	public static SpecChange returnToEnd() {
		return new SpecChange(spec -> edit("ReturnToEnd", spec, "\\[pc \\|-> \"\\w+\"", "[pc |-> \"Done\""));
	}

	/** The one place where a mutant edits generated text with a pattern: an edit that leaves the text unchanged fails and names the mutation. */
	private static GeneratedSpec edit(String mutation, GeneratedSpec spec, String pattern, String replacement) {
		String text = spec.main().tla();
		String edited = Pattern.compile(pattern).matcher(text).replaceAll(replacement);
		if (edited.equals(text)) {
			throw new IllegalStateException("mutation " + mutation + " leaves the spec unchanged: no text matches " + pattern);
		}
		return new GeneratedSpec(new Module(spec.main().name(), edited), spec.atomic(), spec.cfg(), spec.actions());
	}
}
