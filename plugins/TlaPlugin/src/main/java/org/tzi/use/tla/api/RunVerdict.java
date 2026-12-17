package org.tzi.use.tla.api;

import java.util.List;
import java.util.Optional;

/**
 * What tla-verdict.json holds for one run of tla: the outcome and the facts that back it. counts and actions are present
 * when TLC found no error, violated and steps when TLC found a violation, message on an evaluation error, and refusals
 * on a refusal or a timeout.
 */
public record RunVerdict(Optional<String> model, VerdictOutcome outcome, Optional<NoError> counts, List<String> actions,
		List<String> violated, Optional<Integer> steps, Optional<String> message, List<Refusal> refusals) {
	public RunVerdict {
		actions = List.copyOf(actions);
		violated = List.copyOf(violated);
		refusals = List.copyOf(refusals);
	}
}
