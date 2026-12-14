package org.tzi.use.tla.harness;

import java.util.function.Function;

/** The live claims of U1 (refusals of the read stage), of U3 (settings steps) and of U4 (fairness and liveness). */
public final class AllClaims implements Function<CoverageRow, LiveClaim> {
	private final RefusalClaims u1 = new RefusalClaims();
	private final StepClaims u3 = new StepClaims();
	private final LivenessClaims u4 = new LivenessClaims();

	@Override
	public LiveClaim apply(CoverageRow row) {
		return switch (row.unit().n()) {
			case 3 -> u3.apply(row);
			case 4 -> u4.apply(row);
			default -> u1.apply(row);
		};
	}
}
