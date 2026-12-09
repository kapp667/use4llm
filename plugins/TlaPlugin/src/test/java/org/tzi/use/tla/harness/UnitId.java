package org.tzi.use.tla.harness;

/** A unit U1 to U13. */
public record UnitId(int n) {
	public UnitId {
		if (n < 1 || n > 13) {
			throw new IllegalArgumentException("unit out of range: " + n);
		}
	}

	public static UnitId parse(String text) {
		if (!text.matches("U[0-9]+")) {
			throw new IllegalArgumentException("bad unit: " + text);
		}
		return new UnitId(Integer.parseInt(text.substring(1)));
	}
}
