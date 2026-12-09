package org.tzi.use.tla.core;

/**
 * Everything the emitter writes from. U1 plans nothing, so no production code builds a Program. U3 fills the three
 * components with the checked model, the check plan and the prelude.
 */
public record Program(CheckedModel model, CheckPlan plan, Prelude prelude) {
}
