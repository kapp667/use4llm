package org.tzi.use.tla.store;

/** A package-private base whose public static method a public subclass inherits. */
class FixturePortBase {
	public static String leak() {
		return "leak";
	}
}
