package org.tzi.use.tla.api;

/** One step of the state graph, labelled with the TLA+ name of the action that TLC's actionlabels dump gives it. */
public record Edge(StateId from, StateId to, String action) {
}
