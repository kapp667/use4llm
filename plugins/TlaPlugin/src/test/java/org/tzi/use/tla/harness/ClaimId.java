package org.tzi.use.tla.harness;

/** A claim id such as a-17, b-7 or n-1. */
public record ClaimId(String value) {
	public ClaimId {
		if (!value.matches("[abn]-[0-9]+")) {
			throw new IllegalArgumentException("bad claim id: " + value);
		}
	}
}
