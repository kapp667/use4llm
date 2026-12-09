package org.tzi.use.tla.api;

/** How the model checker runs: whether it dumps the state graph, and the timeout in seconds. */
public record TlcRunOptions(boolean dumpGraph, int timeoutSeconds) {
}
