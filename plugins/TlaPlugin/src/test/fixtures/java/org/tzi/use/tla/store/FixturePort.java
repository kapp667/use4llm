package org.tzi.use.tla.store;

/** Route 5: a port with a public field, a public nested class and an inherited public method that no table row lists. */
public final class FixturePort extends FixturePortBase {
	/** A field that no signature names. */
	public static int RAW = 1;

	private FixturePort() {
	}

	public static String own() {
		return "own";
	}

	/** A nested class that no signature names. */
	public static final class Raw {
	}
}
