package org.tzi.use.tla.read;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.tzi.use.main.Session;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.uml.mm.MModel;
import org.tzi.use.uml.ocl.value.Value;
import org.tzi.use.uml.sys.MSystem;

/** Reads the USE session: the model and the constant values that the session holds. */
final class SessionReader {
	private SessionReader() {
	}

	static Outcome<Source> read(Session session) {
		Optional<MModel> model = Optional.empty();
		ConstantValues constants = new NoConstants();
		if (session.hasSystem()) {
			MSystem system = session.system();
			model = Optional.of(system.model());
			if (system.hasConstantValues()) {
				Map<String, Value> values = new LinkedHashMap<>();
				for (String name : system.model().constants().keySet()) {
					Value value = system.constantValue(name);
					if (value != null) {
						values.put(name, value);
					}
				}
				constants = new Valued(values);
			}
		}
		return Source.of(model, constants, Set.<RefusalCode>of());
	}
}
