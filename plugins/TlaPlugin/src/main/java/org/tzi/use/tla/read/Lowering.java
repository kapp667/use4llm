package org.tzi.use.tla.read;

import java.util.List;
import java.util.Set;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.NonEmptyList;

/** Lowers the model into the intermediate model, or refuses each construct that it does not support. */
final class Lowering {
	private Lowering() {
	}

	static Outcome<LoweredModel> lower(Source source, Settings settings, Set<RefusalCode> disabled) {
		Refusals refusals = new Refusals(disabled);
		Ir.Model model = StateLowering.lower(source, settings, refusals);
		List<Refusal> all = refusals.all();
		if (!all.isEmpty()) {
			return new Refused<>(new NonEmptyList<>(all.get(0), all.subList(1, all.size())));
		}
		return new Ok<>(new LoweredModel(model, settings));
	}
}
