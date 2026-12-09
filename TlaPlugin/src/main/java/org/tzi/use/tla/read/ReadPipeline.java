package org.tzi.use.tla.read;

import java.util.Set;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.Refused;
import org.tzi.use.tla.api.Settings;

/** The read stages after the session: settings, then lowering. Both the production reader and the test port run it. */
final class ReadPipeline {
	private ReadPipeline() {
	}

	static Outcome<LoweredModel> lower(Outcome<Source> source, Set<RefusalCode> disabled) {
		return switch (source) {
			case Refused<Source> refused -> new Refused<>(refused.refusals());
			case Ok<Source> ok -> fromSource(ok.value(), disabled);
		};
	}

	private static Outcome<LoweredModel> fromSource(Source source, Set<RefusalCode> disabled) {
		Outcome<Settings> settings = SettingsParser.parse(source, disabled);
		return switch (settings) {
			case Refused<Settings> refused -> new Refused<>(refused.refusals());
			case Ok<Settings> ok -> Lowering.lower(source, ok.value(), disabled);
		};
	}
}
