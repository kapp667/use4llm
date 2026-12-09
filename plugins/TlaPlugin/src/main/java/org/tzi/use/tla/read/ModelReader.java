package org.tzi.use.tla.read;

import java.util.Optional;
import java.util.Set;
import org.tzi.use.main.Session;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;

/** The USE adapter's port: the loaded session in, the lowered model out. */
public final class ModelReader {
	private ModelReader() {
	}

	public static Outcome<LoweredModel> read(Session session) {
		return ReadPipeline.lower(SessionReader.read(session), Set.of());
	}

	/** The name of the loaded model, or nothing when no model is loaded. */
	public static Optional<String> modelName(Session session) {
		return session.hasSystem() ? Optional.of(session.system().model().name()) : Optional.empty();
	}
}
