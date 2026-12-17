package org.tzi.use.tla.harness;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** Runs each live claim and its mutant, counts the pending rows. */
public final class ClaimHarness {
	private ClaimHarness() {
	}

	public static Summary run(List<CoverageRow> rows, Set<UnitId> closed, Function<CoverageRow, LiveClaim> claims) {
		int live = 0;
		int pending = 0;
		int failed = 0;
		int surviving = 0;
		for (CoverageRow row : rows) {
			if (!CoverageCheck.isLive(row, closed)) {
				pending++;
				continue;
			}
			live++;
			LiveClaim claim = claims.apply(row);
			// A claim whose stage refuses or whose TLC fails on the plugin is a failed claim, and has no mutant to run.
			boolean holds;
			try {
				holds = claim.holds(Optional.empty());
			} catch (RuntimeException | AssertionError e) {
				holds = false;
			}
			if (!holds) {
				failed++;
				continue;
			}
			if (row.mutation().isEmpty()) {
				failed++;
			} else {
				// A mutant run that throws (a stage refuses, TLC fails) is an error, never a kill (#213).
				try {
					if (claim.holds(Optional.of(mutation(row.mutation().get())))) {
						surviving++;
					}
				} catch (RuntimeException | AssertionError e) {
					failed++;
				}
			}
		}
		return new Summary(live, pending, failed, surviving);
	}

	/** Loads the MUTATION constant of a class of org.tzi.use.tla.harness.mutations. */
	public static Mutation mutation(String className) {
		try {
			return (Mutation) Class.forName("org.tzi.use.tla.harness.mutations." + className).getField("MUTATION").get(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("no mutation class " + className, e);
		}
	}

	public static void write(Summary summary, Path work) {
		try {
			Files.createDirectories(work);
			Files.writeString(work.resolve("claims.txt"), summary.line() + "\n");
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
