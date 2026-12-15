package org.tzi.use.tla.harness;

import java.util.function.UnaryOperator;
import org.tzi.use.tla.api.GeneratedSpec;

/** A proved claim's mutant that edits the generated text, for a part of the spec that the plan does not hold (the stutter, the Spec formula). */
public record SpecChange(UnaryOperator<GeneratedSpec> change) implements Mutation {
}
