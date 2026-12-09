package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.NonEmptyList;
import org.tzi.use.uml.mm.MModel;

/** The loaded model and its constant values, the only holder of USE objects that the read component passes on. */
public record Source(MModel model, ConstantValues constants) {
	/** Checks that a model is loaded and that every constant has a value. Each check is one rule that disabled may skip. */
	public static Outcome<Source> of(Optional<MModel> model, ConstantValues constants, Set<RefusalCode> disabled) {
		if (model.isEmpty()) {
			if (disabled.contains(RefusalCode.NO_MODEL)) {
				return Refused.of(Refusal.of(RefusalCode.UNKNOWN_MODEL_ELEMENT, Site.none(), "a model with no element"));
			}
			return Refused.of(Refusal.of(RefusalCode.NO_MODEL, Site.none()));
		}
		MModel m = model.get();
		List<String> missing = new ArrayList<>();
		for (String name : m.constants().keySet()) {
			if (!hasValue(constants, name)) {
				missing.add(name);
			}
		}
		if (!missing.isEmpty() && !disabled.contains(RefusalCode.CONSTANTS_UNSET)) {
			return Refused.of(Refusal.of(RefusalCode.CONSTANTS_UNSET, Site.of(m.name()), String.join(", ", missing)));
		}
		return new Ok<>(new Source(m, constants));
	}

	private static boolean hasValue(ConstantValues constants, String name) {
		return switch (constants) {
			case NoConstants none -> false;
			case Valued valued -> valued.values().containsKey(name);
		};
	}
}
