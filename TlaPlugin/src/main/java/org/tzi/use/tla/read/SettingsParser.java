package org.tzi.use.tla.read;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.InvariantScope;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.ModelSettings;
import org.tzi.use.tla.api.Site;
import org.tzi.use.tla.api.NonEmptyList;
import org.tzi.use.uml.mm.MClass;
import org.tzi.use.uml.mm.MElementAnnotation;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.mm.MOperation;

/**
 * Turns the @tla annotations into typed settings. U1 lowers no key yet, so every key on a class or an operation is
 * refused with SETTING_UNSUPPORTED, one line per key. The key table of the spec is the next unit's work.
 */
final class SettingsParser {
	private SettingsParser() {
	}

	static Outcome<Settings> parse(Source source, Set<RefusalCode> disabled) {
		MModel model = source.model();
		List<Refusal> refusals = new ArrayList<>();
		for (MClass cls : model.classes()) {
			unsupported(cls.name(), cls.getAllAnnotations(), refusals, disabled);
			for (MOperation op : cls.operations()) {
				unsupported(cls.name() + "::" + op.name(), op.getAllAnnotations(), refusals, disabled);
			}
		}
		if (!refusals.isEmpty()) {
			return new Refused<>(new NonEmptyList<>(refusals.get(0), refusals.subList(1, refusals.size())));
		}
		ModelSettings none = new ModelSettings(Optional.empty(), InvariantScope.EVERY_STATE, Map.of(), Map.of(),
				Optional.empty(), true);
		return new Ok<>(new Settings(none, Map.of(), Map.of(), Map.of(), List.of()));
	}

	private static void unsupported(String element, Map<String, MElementAnnotation> annotations,
			List<Refusal> refusals, Set<RefusalCode> disabled) {
		if (disabled.contains(RefusalCode.SETTING_UNSUPPORTED)) {
			return;
		}
		for (MElementAnnotation annotation : annotations.values()) {
			for (Map.Entry<String, String> key : annotation.getValues().entrySet()) {
				refusals.add(Refusal.of(RefusalCode.SETTING_UNSUPPORTED, Site.of(element), key.getKey(), key.getValue()));
			}
		}
	}
}
