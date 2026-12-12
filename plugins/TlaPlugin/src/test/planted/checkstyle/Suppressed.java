package org.tzi.use.tla.api;

import java.util.ArrayList;
import java.util.List;

/** Route 7, claim P28: a class that silences a warning. The gate step planted-checkstyle runs Checkstyle on it. */
public final class Suppressed {
	@SuppressWarnings("unchecked")
	public List<String> names() {
		return new ArrayList<>();
	}
}
