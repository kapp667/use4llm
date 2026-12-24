package org.tzi.use.tla.harness;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Removed;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;

/**
 * The 2 live claims of U10: ENABLED in an invariant. b-60 holds when the rows that TLC prints for the plugin's spec of the
 * lock (state, and the enabled value of each worker) equal the rows of the hand-written PlusCal judge. b-62 holds when the
 * plugin removes the step with oclIsEnabled() from the slice with ENABLED_OUTSIDE_INVARIANT and removes each invariant that reads it. A mutant that is a spec change runs under StepRun's state bound. A stage that refuses and a TLC that
 * gives no state count fail the run with their text: they never kill a mutant.
 */
public final class EnabledClaims implements Function<CoverageRow, LiveClaim> {
	/** The invariants of refuse-enabled-body.use that read the removed step. The slice removes each of them. */
	public static final List<String> BODY_INVARIANTS = List.of("Lock::SomeoneCanMove", "Lock::EnP1", "Lock::EnP2");

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> switch (id) {
			case "b-60" -> rowsEqualTheJudge(mutant);
			case "b-62" -> bodyRefused(mutant);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
	}

	private static boolean rowsEqualTheJudge(Optional<Mutation> mutant) {
		LoweredModel lowered = ClaimModels.lowered(ClaimModels.handoverText("b/u7-lock.use"), new NoConstants());
		GeneratedSpec spec = StepRun.emit(lowered, mutant).orElseThrow(() -> new AssertionError("a stage refused u7-lock.use"));
		if (mutant.isPresent() && mutant.get() instanceof SpecChange) {
			spec = StepRun.bounded(spec);
		}
		EnabledProbe.Rows generated = EnabledProbe.probed(spec.main().name().value(), spec.main().tla(), spec.cfg());
		return generated.distinct() == 9 && generated.rows().equals(EnabledProbe.judge("lock").rows());
	}

	private static boolean bodyRefused(Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		Outcome<LoweredModel> out = Steps.read(Models.compile(ClaimModels.handoverText("b/refuse-enabled-body.use")), new NoConstants(), disabled);
		return Removal.removed(out, RefusalCode.ENABLED_OUTSIDE_INVARIANT, "W::run") && BODY_INVARIANTS.stream().allMatch(name -> out instanceof Ok<LoweredModel> ok
				&& ok.value().slice().entries().stream().anyMatch(e -> Removal.named(e.element().toString(), name) && e.status() instanceof Removed));
	}
}
