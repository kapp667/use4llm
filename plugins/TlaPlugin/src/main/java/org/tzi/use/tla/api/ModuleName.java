package org.tzi.use.tla.api;

import java.util.Set;

/** A module name that is not the name of a standard TLA+ module. */
public final class ModuleName {
	private static final Set<String> STANDARD = Set.of("Integers", "Naturals", "Sequences", "FiniteSets", "TLC", "Bags",
			"Reals", "Bits", "TLAPS");
	private final String text;

	private ModuleName(String text) {
		this.text = text;
	}

	public static Outcome<ModuleName> of(String text) {
		if (STANDARD.contains(text)) {
			return Refused.of(Refusal.of(RefusalCode.MODULE_NAME_RESERVED, Site.of(text), text));
		}
		return new Ok<>(new ModuleName(text));
	}

	public String value() {
		return text;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof ModuleName m && m.text.equals(text);
	}

	@Override
	public int hashCode() {
		return text.hashCode();
	}

	@Override
	public String toString() {
		return text;
	}
}
