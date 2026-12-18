package org.tzi.use.tla.harness;

import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Steps;

/**
 * The 3 live claims of U7: choice. a-14 runs pick.use (any, with, and the invariants that use them) and compares the
 * reachable (s, ok, n) with the hand-written judge of the handover. n-2 runs u4a-choice.use (an either and a with in
 * two process steps) and compares the full states, program counters included, with the PlusCal judge. b-41 refuses an
 * either outside a process step. A mutant is killed by TLC's verdict, by a projection that differs from the judge's,
 * or by the refusal that b-41 asks for. A stage that refuses, or a TLC that fails, fails the run with its message.
 */
public final class ChoiceClaims implements Function<CoverageRow, LiveClaim> {
	public static final int PICK_STATES = 8;
	public static final int CHOICE_STATES = 7;

	@Override
	public LiveClaim apply(CoverageRow row) {
		String id = row.id().value();
		return mutant -> switch (id) {
			case "a-14" -> pick(mutant);
			case "n-2" -> choice(mutant);
			case "b-41" -> refused(mutant);
			default -> throw new IllegalStateException("no scenario for " + id);
		};
	}

	public static LoweredModel pickModel() {
		return ClaimModels.lowered(ClaimModels.handoverText("a/pick.use"), new NoConstants());
	}

	public static TlcVerdict verdict(LoweredModel model, Optional<Mutation> mutant) {
		return StepRun.checked(model, mutant);
	}

	private static boolean pick(Optional<Mutation> mutant) {
		return verdict(pickModel(), mutant) instanceof NoError ok && ok.distinct() == PICK_STATES
				&& ChoiceJudges.generatedPickRows(ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values())
						.equals(ChoiceJudges.pickRows(ChoiceJudges.judge("Pick")));
	}

	private static boolean choice(Optional<Mutation> mutant) {
		return verdict(ProcessClaims.lowered("u4a-choice.use"), mutant) instanceof NoError ok && ok.distinct() == CHOICE_STATES
				&& ChoiceJudges.generatedChoiceRows(ok.graph().orElseThrow(() -> new AssertionError("TLC gave no state graph")).states().values())
						.equals(ChoiceJudges.choiceRows(ChoiceJudges.judge("ChoiceJudge")));
	}

	private static boolean refused(Optional<Mutation> mutant) {
		Set<RefusalCode> disabled = mutant.isPresent() && mutant.get() instanceof DisableRule rule ? Set.of(rule.code()) : Set.of();
		return Removal.removed(Steps.read(Models.compile(ClaimModels.handoverText("b/refuse-either-outside.use")), new NoConstants(), disabled),
				RefusalCode.CHOICE_OUTSIDE_PROCESS, "World::setup");
	}
}
