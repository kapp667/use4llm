package org.tzi.use.tla.harness;

import java.util.function.Function;

/** The live claims of U1 (refusals of the read stage), of U3 (settings steps) of U4 (fairness and liveness) of U5 (labelled bodies and await) and of U6 (processes). */
public final class AllClaims implements Function<CoverageRow, LiveClaim> {
	private final RefusalClaims u1 = new RefusalClaims();
	private final StepClaims u3 = new StepClaims();
	private final LivenessClaims u4 = new LivenessClaims();
	private final CallClaims u5 = new CallClaims();
	private final ProcessClaims u6 = new ProcessClaims();

	@Override
	public LiveClaim apply(CoverageRow row) {
		return switch (row.unit().n()) {
			case 3 -> u3.apply(row);
			case 4 -> u4.apply(row);
			case 5 -> u5.apply(row);
			case 6 -> u6.apply(row);
			default -> u1.apply(row);
		};
	}
}
