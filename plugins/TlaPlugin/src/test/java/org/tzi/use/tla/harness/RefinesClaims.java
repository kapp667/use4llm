package org.tzi.use.tla.harness;

import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;

/**
 * The 3 live claims of U9: a refines atomic map lowered to PROPERTY Refines. b-8 holds when TLC finds no error and
 * 17 distinct states on the locked counter whose map hides the lock. b-9 holds when TLC reports Refines violated after
 * one step (a trace of 2 states) on the same model with no map. b-11 holds when the plugin refuses a settings step under
 * refines atomic. A mutant is killed only by a verdict of the other kind, NoError or PropertyViolated. Any other
 * verdict is a failed TLC run, and it fails the claim run with its text.
 */
public final class RefinesClaims implements Function<CoverageRow, LiveClaim> {
	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> switch (id) {
			case "b-8" -> locked(mutant);
			case "b-9" -> wrong(mutant);
			case "b-11" -> bumpRefused(mutant);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
	}

	public static LoweredModel lowered(String file) {
		return ClaimModels.lowered(Env.resource("models/" + file), new NoConstants());
	}

	/** The verdict of the spec of a model with the mutant, which must be NoError or PropertyViolated of Refines. */
	public static TlcVerdict verdict(String file, Optional<Mutation> mutant) {
		TlcVerdict verdict = StepRun.checked(lowered(file), mutant);
		if (verdict instanceof NoError || verdict instanceof PropertyViolated violated && violated.names().equals(java.util.List.of("Refines"))) {
			return verdict;
		}
		throw new AssertionError("TLC gave neither NoError nor a violation of Refines on " + file + ": " + verdict);
	}

	private static boolean locked(Optional<Mutation> mutant) {
		return verdict("u9c-locked.use", mutant) instanceof NoError ok && ok.distinct() == 17;
	}

	private static boolean wrong(Optional<Mutation> mutant) {
		return verdict("u9c-wrong.use", mutant) instanceof PropertyViolated violated && violated.trace().size() == 2;
	}

	/** No TLC run: the model's step bump is unbounded, and the claim is the refusal. */
	private static boolean bumpRefused(Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return ProcedureClaims.refusalsOf(Env.resource("models/u9c-bump.use"), disabled).stream()
				.anyMatch(r -> r.code() == RefusalCode.REFINES_NON_PROCESS_STEP && r.site().element().equals("Counter::bump"));
	}
}
