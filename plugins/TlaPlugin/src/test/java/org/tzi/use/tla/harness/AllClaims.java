package org.tzi.use.tla.harness;

import java.util.function.Function;

/** The live claims of U1 (refusals of the read stage), of U3 (settings steps) of U4 (fairness and liveness) of U5 (labelled bodies and await) of U6 (processes) of U7 (choice), of U8 (procedures), of U9 (refinement), of U10 (ENABLED), of U11 (expressions) and of U12 (collections and limits). */
public final class AllClaims implements Function<CoverageRow, LiveClaim> {
	private final RefusalClaims u1 = new RefusalClaims();
	private final StepClaims u3 = new StepClaims();
	private final LivenessClaims u4 = new LivenessClaims();
	private final CallClaims u5 = new CallClaims();
	private final ProcessClaims u6 = new ProcessClaims();
	private final ChoiceClaims u7 = new ChoiceClaims();
	private final ProcedureClaims u8 = new ProcedureClaims();
	private final RefinesClaims u9 = new RefinesClaims();
	private final EnabledClaims u10 = new EnabledClaims();
	private final ExprClaims u11 = new ExprClaims();
	private final CollectionClaims u12 = new CollectionClaims();

	@Override
	public LiveClaim apply(CoverageRow row) {
		return switch (row.unit().n()) {
			case 3 -> u3.apply(row);
			case 4 -> u4.apply(row);
			case 5 -> u5.apply(row);
			case 6 -> u6.apply(row);
			case 7 -> u7.apply(row);
			case 8 -> u8.apply(row);
			case 9 -> u9.apply(row);
			case 10 -> u10.apply(row);
			case 11 -> u11.apply(row);
			case 12 -> u12.apply(row);
			default -> u1.apply(row);
		};
	}
}
