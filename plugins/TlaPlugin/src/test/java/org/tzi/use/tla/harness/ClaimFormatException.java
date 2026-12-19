package org.tzi.use.tla.harness;

/** A row of coverage.tsv that the parser cannot type. The message names the row. */
public final class ClaimFormatException extends IllegalArgumentException {
	private static final long serialVersionUID = 1L;

	public ClaimFormatException(String row, String reason) {
		super("row " + row + ": " + reason);
	}
}
