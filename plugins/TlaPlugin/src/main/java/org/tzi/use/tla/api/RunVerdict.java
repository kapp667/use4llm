package org.tzi.use.tla.api;

import java.util.List;
import java.util.Optional;

/**
 * What tla-verdict.json holds for one run of tla: the outcome and the facts that back it. counts and actions are present
 * when TLC found no error, violated and steps when TLC found a violation, message on an evaluation error, and refusals
 * on a refusal or a timeout. slice is present when the model reader returned Ok, neverEnabled when TLC found no
 * error, unexpected and expectedTranslated when the run had -expect. otherAnnotations lists the annotations of other tools
 * that the model reader left alone.
 */
public record RunVerdict(Optional<String> model, VerdictOutcome outcome, Optional<NoError> counts, List<String> actions,
		List<String> violated, Optional<Integer> steps, Optional<String> message, List<Refusal> refusals, Optional<Slice> slice,
		Optional<List<ElementRef>> neverEnabled, Optional<List<ElementRef>> unexpected, Optional<List<String>> expectedTranslated,
		List<String> otherAnnotations) {
	public RunVerdict {
		actions = List.copyOf(actions);
		violated = List.copyOf(violated);
		refusals = List.copyOf(refusals);
		otherAnnotations = List.copyOf(otherAnnotations);
	}

	/** The verdict of a run on a model that carries no annotation of another tool. */
	public RunVerdict(Optional<String> model, VerdictOutcome outcome, Optional<NoError> counts, List<String> actions, List<String> violated,
			Optional<Integer> steps, Optional<String> message, List<Refusal> refusals, Optional<Slice> slice, Optional<List<ElementRef>> neverEnabled,
			Optional<List<ElementRef>> unexpected, Optional<List<String>> expectedTranslated) {
		this(model, outcome, counts, actions, violated, steps, message, refusals, slice, neverEnabled, unexpected, expectedTranslated, List.of());
	}
}
