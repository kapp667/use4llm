package org.tzi.use.tla.api;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What a run with TLC's "no error" covered. neverEnabled: the source of each action that no edge label maps to through
 * GeneratedSpec.sources, matched by the exact name, never by a prefix. unexpected:
 * with -expect, each removed, omitted or never-enabled element that the file does not name. expectedButTranslated:
 * each entry of the file that names a translated and enabled element, or no element.
 */
public record RunScope(List<ElementRef> neverEnabled, List<ElementRef> unexpected, List<String> expectedButTranslated, VerdictOutcome outcome) {
	public RunScope {
		neverEnabled = List.copyOf(neverEnabled);
		unexpected = List.copyOf(unexpected);
		expectedButTranslated = List.copyOf(expectedButTranslated);
	}

	public static RunScope of(Slice slice, GeneratedSpec spec, StateGraph graph, Optional<ExpectedSlice> expected) {
		Map<String, Long> edges = graph.edgesPerAction();
		Set<ElementRef> never = new LinkedHashSet<>();
		for (String action : spec.actions()) {
			ElementRef source = spec.sources().get(action);
			boolean labelled = edges.keySet().stream().map(spec.sources()::get).anyMatch(e -> e != null && e.equals(source));
			if (source != null && !labelled) {
				never.add(source);
			}
		}
		List<ElementRef> outside = new ArrayList<>();
		slice.entries().stream().filter(e -> !(e.status() instanceof Translated)).forEach(e -> outside.add(e.element()));
		never.stream().filter(e -> !outside.contains(e)).forEach(outside::add);
		if (expected.isEmpty()) {
			boolean whole = outside.isEmpty();
			return new RunScope(List.copyOf(never), List.of(), List.of(), whole ? VerdictOutcome.PASS : VerdictOutcome.PARTIAL_PASS);
		}
		Set<String> named = new LinkedHashSet<>(expected.get().elements());
		List<ElementRef> unexpected = outside.stream().filter(e -> !named.contains(e.toString())).toList();
		Set<String> outsideNames = new LinkedHashSet<>();
		outside.forEach(e -> outsideNames.add(e.toString()));
		List<String> translated = named.stream().filter(n -> !outsideNames.contains(n)).toList();
		return new RunScope(List.copyOf(never), unexpected, translated, unexpected.isEmpty() ? VerdictOutcome.PASS : VerdictOutcome.PARTIAL_PASS);
	}
}
