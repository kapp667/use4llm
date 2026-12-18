package org.tzi.use.tla.core;

/**
 * Everything the emitter writes from. U1 plans nothing, so no production code builds a Program. U3 fills the three
 * components with the checked model, the check plan and the prelude.
 */
public record Program(CheckedModel model, CheckPlan plan, Prelude prelude, org.tzi.use.tla.api.Slice slice) {
	/** A program of a whole model. */
	public Program(CheckedModel model, CheckPlan plan, Prelude prelude) {
		this(model, plan, prelude, new org.tzi.use.tla.api.Slice(java.util.List.of(), java.util.List.of()));
	}
}
