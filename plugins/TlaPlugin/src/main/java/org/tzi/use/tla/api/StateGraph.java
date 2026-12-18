package org.tzi.use.tla.api;

import java.util.Map;
import java.util.Set;

/** The state dump of a checker run, present when the run options ask for it. */
public record StateGraph(Map<StateId, State> states, Set<StateId> initial, Set<Edge> edges) {
	public StateGraph {
		states = Map.copyOf(states);
		initial = Set.copyOf(initial);
		edges = Set.copyOf(edges);
	}

	/** The number of edges that each action label marks. The one place that counts them. */
	public java.util.Map<String, Long> edgesPerAction() {
		return edges.stream().collect(java.util.stream.Collectors.groupingBy(Edge::action, java.util.stream.Collectors.counting()));
	}
}
