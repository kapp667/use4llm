package org.tzi.use.tla.api;

import java.util.List;

/** The elements that a project expects outside the run, one per line of the -expect file, as the verdict file names them. */
public record ExpectedSlice(List<String> elements) {
	public ExpectedSlice {
		elements = List.copyOf(elements);
	}
}
