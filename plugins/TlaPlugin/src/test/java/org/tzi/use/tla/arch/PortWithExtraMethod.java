package org.tzi.use.tla.arch;

/** A port-like class with one method that its table row does not list; the conformance check must report it. */
public final class PortWithExtraMethod {
	private PortWithExtraMethod() {
	}

	public static String listed(int n) {
		return Integer.toString(n);
	}

	public static void unlisted(java.util.List<String> names) {
		names.clear();
	}
}
