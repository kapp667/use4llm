package org.tzi.use.tla.api;

import java.nio.file.Path;
import java.util.Optional;

/** The files that SpecWriter wrote: the main module, the atomic module when the model has a refinement, and the cfg. */
public record SpecFiles(Path main, Optional<Path> atomic, Path cfg) {
}
