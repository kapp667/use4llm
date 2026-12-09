package org.tzi.use.tla.harness;

import java.util.function.Function;

/** The live claims of U1 (refusals of the read stage) and of U3 (settings steps). */
public final class AllClaims implements Function<CoverageRow, LiveClaim> {
	private final RefusalClaims u1 = new RefusalClaims();
	private final StepClaims u3 = new StepClaims();

	@Override
	public LiveClaim apply(CoverageRow row) {
		return row.unit().n() == 3 ? u3.apply(row) : u1.apply(row);
	}
}
