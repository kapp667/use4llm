package org.tzi.use.tla.core;

import org.tzi.use.tla.api.Outcome;

/** Claim P30: a class that parks a result in a variable named unused. The gate step planted-checkstyle runs Checkstyle on it. */
public final class IgnoredName {
	private static Outcome<String> f() {
		return null;
	}

	public void run() {
		var unused = f();
	}
}
