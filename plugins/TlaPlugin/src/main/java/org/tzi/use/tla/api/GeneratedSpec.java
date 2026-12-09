package org.tzi.use.tla.api;

import java.util.Optional;

/** The text of a spec, before SpecWriter writes it. atomic is present exactly when the plan holds Refines. */
public record GeneratedSpec(Module main, Optional<Module> atomic, String cfg) {
}
