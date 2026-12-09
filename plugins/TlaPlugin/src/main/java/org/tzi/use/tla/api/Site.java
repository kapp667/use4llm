package org.tzi.use.tla.api;

import java.util.Optional;

/** The element a refusal names, with its source position when the model has one. "-" names no element. */
public record Site(String element, Optional<SourcePos> pos) {
	public static Site of(String element) {
		return new Site(element, Optional.empty());
	}

	public static Site none() {
		return of("-");
	}
}
