package org.tzi.use.tla.api;

import java.util.Arrays;
import java.util.List;

/** One refusal: its code, the element it names and the arguments of the code's one template. */
public record Refusal(RefusalCode code, Site site, List<String> args) {
	public Refusal {
		args = List.copyOf(args);
		int slots = code.format().split("\\{\\}", -1).length - 1;
		if (args.size() != slots) {
			throw new PluginError(code + " takes " + slots + " arguments, got " + args.size());
		}
	}

	public static Refusal of(RefusalCode code, Site site, Object... args) {
		return new Refusal(code, site, Arrays.stream(args).map(String::valueOf).toList());
	}

	/** The code's template with the arguments in its {} slots. */
	public String message() {
		return code.format(args.toArray());
	}
}
