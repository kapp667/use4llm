package org.tzi.use.tla.harness;

import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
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
		return Optional.of(CoreTestPort.emit(program));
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

	/** The verdict of the plugin on a lowered model with the mutant applied. */
	public static Optional<TlcVerdict> verdict(LoweredModel lowered, Optional<Mutation> mutant) {
		return emit(lowered, mutant).flatMap(StepRun::tlc);
	}
}
