package org.tzi.use.tla.harness;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Module;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SpecFiles;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.store.SpecWriter;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.tlc.TlcRunner;

/** One run of the plugin's pipeline on a lowered model, with a claim's mutant applied: plan, change, emit, write, TLC. */
public final class StepRun {
	private StepRun() {
	}

	/** The plan of a lowered model. A ProgramChange of a claim returns the plan of its broken variant. */
	public static Program planOf(LoweredModel lowered) {
		return Out.ok(CoreTestPort.plan(lowered, Set.of()));
	}

	/** The spec of the model, or empty when a stage refuses it. */
	public static Optional<GeneratedSpec> emit(LoweredModel lowered, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		Outcome<Program> planned = CoreTestPort.plan(lowered, disabled);
		if (!(planned instanceof Ok<Program> ok)) {
			return Optional.empty();
		}
		Program program = ok.value();
		if (mutant.isPresent() && mutant.get() instanceof ProgramChange change) {
			program = change.change().apply(program);
		}
		GeneratedSpec spec = CoreTestPort.emit(program);
		if (mutant.isPresent() && mutant.get() instanceof SpecChange change) {
			spec = change.change().apply(spec);
		}
		return Optional.of(spec);
	}

	/** The verdict of TLC on the generated spec, with the state graph. Empty when a stage refuses. */
	public static Optional<TlcVerdict> tlc(GeneratedSpec spec) {
		Path dir = Env.tempDir("steprun");
		Outcome<SpecFiles> written = SpecWriter.write(spec, dir);
		if (!(written instanceof Ok<SpecFiles> files)) {
			return Optional.empty();
		}
		Outcome<TlcVerdict> verdict = TlcRunner.check(files.value(), Env.tlcJar(), new TlcRunOptions(true, 120));
		return verdict instanceof Ok<TlcVerdict> v ? Optional.of(v.value()) : Optional.empty();
	}

	/**
	 * The deepest state a broken variant's run explores. A program change can make a call start again from its first step
	 * for ever, so that a counter grows without bound and TLC never ends. Every ProgramChange run carries this bound as a
	 * state constraint. No judge of a U5 claim reaches half of it, so the bound cuts only states that no judge has.
	 */
	public static final int MUTANT_DEPTH = 40;

	/** The spec with a state constraint that stops TLC at MUTANT_DEPTH steps from the initial state. */
	static GeneratedSpec bounded(GeneratedSpec spec) {
		String tla = spec.main().tla();
		int end = tla.lastIndexOf("\n====");
		if (end < 0) {
			throw new AssertionError("no module end in " + spec.main().name());
		}
		String bound = "\nMutantBound == TLCGet(\"level\") <= " + MUTANT_DEPTH;
		String cfg = spec.cfg().endsWith("\n") ? spec.cfg() : spec.cfg() + "\n";
		return new GeneratedSpec(new Module(spec.main().name(), tla.substring(0, end) + bound + tla.substring(end)), spec.atomic(), cfg + "CONSTRAINT MutantBound\n");
	}

	/**
	 * The verdict of TLC on the plugin's spec of a lowered model, with the mutant applied. A stage that refuses, a TLC that
	 * fails, crashes or runs out of time each fail with their message. None of them is a verdict, so none of them kills a
	 * mutant. A mutant that is a ProgramChange or a SpecChange runs under MUTANT_DEPTH.
	 */
	public static TlcVerdict checked(LoweredModel lowered, Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		Program program = Out.ok(CoreTestPort.plan(lowered, disabled));
		boolean broken = mutant.isPresent() && (mutant.get() instanceof ProgramChange || mutant.get() instanceof SpecChange);
		if (mutant.isPresent() && mutant.get() instanceof ProgramChange change) {
			program = change.change().apply(program);
		}
		GeneratedSpec spec = CoreTestPort.emit(program);
		if (mutant.isPresent() && mutant.get() instanceof SpecChange change) {
			spec = change.change().apply(spec);
		}
		SpecFiles files = Out.ok(SpecWriter.write(broken ? bounded(spec) : spec, Env.tempDir("steprun")));
		return Out.ok(TlcRunner.check(files, Env.tlcJar(), new TlcRunOptions(true, 120)));
	}

	/** The verdict of the plugin on a lowered model with the mutant applied. */
	public static Optional<TlcVerdict> verdict(LoweredModel lowered, Optional<Mutation> mutant) {
		return emit(lowered, mutant).flatMap(StepRun::tlc);
	}
}
