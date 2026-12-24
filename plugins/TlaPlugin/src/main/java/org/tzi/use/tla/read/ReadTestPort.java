package org.tzi.use.tla.read;

import java.util.Optional;
import java.util.Set;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.uml.mm.MModel;

/** The test port of the USE adapter. It takes a model and constant values the test chose, and a set of disabled rules. */
public final class ReadTestPort {
	private ReadTestPort() {
	}

	public static Outcome<LoweredModel> read(Optional<MModel> model, ConstantValues constants, Set<RefusalCode> disabled) {
		return ReadPipeline.lower(Source.of(model, constants, disabled), disabled);
	}
}
