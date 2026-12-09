package org.tzi.use.tla.api;

/** One refusal: its code, the element it names and the message of the code's one template. */
public record Refusal(RefusalCode code, Site site, String message) {
	public static Refusal of(RefusalCode code, Site site, Object... args) {
		return new Refusal(code, site, code.format(args));
	}
}
