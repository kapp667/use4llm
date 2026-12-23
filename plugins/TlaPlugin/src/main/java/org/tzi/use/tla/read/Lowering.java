package org.tzi.use.tla.read;

import java.util.Set;
import java.util.stream.Stream;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.read.slice.Slicer;

/** Lowers the model into the intermediate model, then keeps the slice that holds no refused construct. */
final class Lowering {
	private Lowering() {
	}

	static Outcome<LoweredModel> lower(Source source, Settings settings, Set<RefusalCode> disabled) {
		// The first draft finds the types that the model builds, which decide the equalities of the second.
		Kinds kinds = new Kinds();
		var drafts = Stream.generate(() -> StateLowering.lower(source, settings, new Refusals(disabled, kinds))).limit(2).toList();
		return Slicer.slice(drafts.getLast(), disabled);
	}
}
