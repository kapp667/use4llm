package org.tzi.use.tla.harness;

import java.util.Optional;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.core.Program;

/**
 * The broken variants of the U6 claims. A step edit rewrites the planned program, found by the shape of its steps, so
 * that it compiles on a plugin that has no process variant yet. A text edit states the text that the spec gives for the
 * Spec formula and for Next.
 */
public final class ProcessChanges {
	private static final String WEAK = " /\\ (\\A r \\in {Inc_Pool[i] : i \\in 1..Len(Inc_Pool)} : WF_vars(Inc_run(r)))";
	private static final String SPEC = "Spec == Init /\\ [][Next]_vars";

	private ProcessChanges() {
	}

	/** Every step loses its await: the step runs whether or not the condition holds. */
	public static ProgramChange awaitDropped() {
		return new ProgramChange(program -> (Program) IrRewrite.rewrite(program,
				node -> node instanceof Ir.Step step ? new Ir.Step(step.label(), Optional.empty(), step.stmts()) : node));
	}

	/** A goto back to the label Start ends the process instead: it writes Done. */
	public static ProgramChange gotoEndsProcess() {
		return new ProgramChange(program -> (Program) IrRewrite.rewrite(program,
				node -> node instanceof Ir.Goto jump && jump.target().name().equals("Start") ? new Ir.Goto(new Ir.LabelRef("Done")) : node));
	}

	/** Next no longer holds the stutter of a run whose processes have all ended. */
	public static SpecChange terminatingDropped() {
		return new SpecChange(spec -> text("TerminatingDropped", spec, " \\/ Terminating", ""));
	}

	/** The Spec formula loses the weak fairness of each process. */
	public static SpecChange fairnessDropped() {
		return new SpecChange(spec -> text("ProcessFairnessDropped", spec, WEAK, ""));
	}

	/** The Spec formula gains the weak fairness of each process. */
	public static SpecChange fairnessAdded() {
		return new SpecChange(spec -> text("ProcessFairnessAdded", spec, SPEC + "\n", SPEC + WEAK + "\n"));
	}

	private static GeneratedSpec text(String mutation, GeneratedSpec spec, String from, String to) {
		String edited = ClaimModels.edit(mutation, spec.main().tla(), from, to);
		return new GeneratedSpec(new Module(spec.main().name(), edited), spec.atomic(), spec.cfg(), spec.actions());
	}
}
