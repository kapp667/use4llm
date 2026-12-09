package org.tzi.use.tla.read;

import java.util.ArrayList;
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
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.NonEmptyList;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MModel;

/**
 * Lowers the model into the intermediate model. U1 lowers no construct, so each element of the allow-list is
 * refused with UNKNOWN_MODEL_ELEMENT, in table order: classes first, then constants in declaration order.
 */
final class Lowering {
	private Lowering() {
	}

	static Outcome<LoweredModel> lower(Source source, Settings settings, Set<RefusalCode> disabled) {
		MModel model = source.model();
		List<Refusal> refusals = new ArrayList<>();
		if (!disabled.contains(RefusalCode.UNKNOWN_MODEL_ELEMENT)) {
			for (MClass cls : model.classes()) {
				refusals.add(Refusal.of(RefusalCode.UNKNOWN_MODEL_ELEMENT, Site.of(cls.name()), "class " + cls.name()));
			}
			for (String constant : model.constants().keySet()) {
				refusals.add(Refusal.of(RefusalCode.UNKNOWN_MODEL_ELEMENT, Site.of(constant), "constant " + constant));
			}
		}
		if (!refusals.isEmpty()) {
			return new Refused<>(new NonEmptyList<>(refusals.get(0), refusals.subList(1, refusals.size())));
		}
		return new Ok<>(new LoweredModel(new Ir.Model(model.name(), List.of()), settings));
	}
}
