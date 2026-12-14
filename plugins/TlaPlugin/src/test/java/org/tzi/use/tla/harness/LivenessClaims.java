package org.tzi.use.tla.harness;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;

/**
 * The 5 live claims of U4. Each claim runs the plugin's pipeline (StepRun) on a model of the spec and compares TLC's
 * verdict with the one the hand-written judge gives. A mutant changes the plan. The claim must fail on it.
 */
public final class LivenessClaims implements Function<CoverageRow, LiveClaim> {
	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> {
			try {
				return switch (id) {
					case "b-21" -> noError("s5-flip-angle-flip.use", 2, mutant) && violated("s5-flip-angle-noop.use", "Angle_C_noop", mutant);
					case "b-22" -> violated("s5-s5-angle.use", "Angle_C_tick", mutant);
					case "b-23" -> noError(handover("b/s5-s5.use"), 9, mutant) && deadlock("s5-s5-deadlock.use", mutant);
					case "b-30" -> counter(mutant);
					case "b-32" -> violated("e1-counter-three.use", "Eventually_Counter_isThree", mutant);
					default -> throw new IllegalStateException("no scenario for " + id);
				};
			} catch (org.opentest4j.AssertionFailedError e) {
				if (mutant.isEmpty()) {
					throw e;
				}
				return false; // a mutant's stage refused: the claim does not hold on it
			}
		};
	}

	private static LoweredModel resource(String file) {
		return ClaimModels.lowered(Env.resource("models/" + file), new NoConstants());
	}

	private static LoweredModel handover(String relative) {
		return ClaimModels.lowered(ClaimModels.handoverText(relative), new NoConstants());
	}

	private static boolean noError(String file, long distinct, Optional<Mutation> mutant) {
		return noError(resource(file), distinct, mutant);
	}

	private static boolean noError(LoweredModel model, long distinct, Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(model, mutant);
		return verdict.isPresent() && verdict.get() instanceof NoError ok && ok.distinct() == distinct;
	}

	private static boolean violated(String file, String property, Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(resource(file), mutant);
		return verdict.isPresent() && verdict.get() instanceof PropertyViolated v && v.name().equals(property);
	}

	private static boolean deadlock(String file, Optional<Mutation> mutant) {
		Optional<TlcVerdict> verdict = StepRun.verdict(resource(file), mutant);
		if (verdict.isEmpty() || !(verdict.get() instanceof Deadlock d) || d.trace().isEmpty()) {
			return false;
		}
		var last = d.trace().get(d.trace().size() - 1).values();
		return "(C_1 :> 2)".equals(String.valueOf(last.get("C_n")).trim()) && "(C_1 :> 2)".equals(String.valueOf(last.get("C_k")).trim());
	}

	/** e1-counter.use: the cfg names the three properties, Spec carries WF_vars(Counter_inc), TLC finds 4 distinct states and no error. */
	private static boolean counter(Optional<Mutation> mutant) {
		LoweredModel model = handover("b/e1-counter.use");
		Optional<GeneratedSpec> spec = StepRun.emit(model, mutant);
		if (spec.isEmpty()) {
			return false;
		}
		List<String> cfg = spec.get().cfg().lines().map(String::strip).toList();
		boolean names = cfg.containsAll(List.of("PROPERTY Always_Counter_inRange", "PROPERTY Eventually_Counter_isTwo",
				"PROPERTY LeadsTo_Counter_isZero_isTwo", "CHECK_DEADLOCK FALSE"));
		boolean fair = spec.get().main().tla().contains("Spec == Init /\\ [][Next]_vars /\\ WF_vars(Counter_inc)");
		Optional<TlcVerdict> verdict = StepRun.tlc(spec.get());
		return names && fair && verdict.isPresent() && verdict.get() instanceof NoError ok && ok.distinct() == 4;
	}
}
