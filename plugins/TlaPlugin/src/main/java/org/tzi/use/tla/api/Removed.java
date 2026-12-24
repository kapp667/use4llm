package org.tzi.use.tla.api;

/** The element is not in the spec, because the plugin cannot translate it or it reads such an element. */
public sealed interface Removed extends ElementStatus permits RemovedByCode, RemovedByDependency {
}
