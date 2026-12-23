package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.InvariantViolated;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.RemovedByCode;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;

/**
 * A {@code subsets} end is checked in the generated spec as USE's check of the structure checks it. No end of these
 * models has a bound, so the verdict comes from {@code subsets} alone.
 */
class SubsetsTest {
	private static final String CROSSED_HOLDS = "subsets/subsets-crossed-holds";
	private static final String CROSSED_VIOLATED = "subsets/subsets-crossed-violated";

	/** The pairs of the smaller association are never swapped, as if the end subset the end of the same side. */
	private static ProgramChange neverSwapped(String model) {
		return ClaimScript.modelEdit("SubsetsNeverSwapped", model, "subsets wideB", "subsets wideA");
	}

	private static SpecChange noCheck(String invariant) {
		return ClaimScript.textEdit("NoSubsetsCheck", "(?m)^INVARIANT " + invariant + "$", "");
	}

	@Test
	void S1_linksInsideTheSubsettedAssociationPass() {
		ClaimScript.withExitCode("subsets/subsets-holds").assertPass(3);
	}

	@Test
	void S2_aLinkInTheSmallerAssociationOnlyIsAViolation() {
		String model = "subsets/subsets-violated";
		ClaimScript.withExitCode(model).assertViolated(1, "Lead_leads_subsets");
		assertInstanceOf(NoError.class, ClaimScript.broken(model, noCheck("Lead_leads_subsets")).orElseThrow());
	}

	@Test
	void S3_aFirstEndThatSubsetsASecondEndHoldsForTheSwappedLink() {
		ClaimScript.of(CROSSED_HOLDS).assertPass(4);
		assertInstanceOf(InvariantViolated.class, ClaimScript.broken(CROSSED_HOLDS, neverSwapped(CROSSED_HOLDS)).orElseThrow());
	}

	@Test
	void S4_aFirstEndThatSubsetsASecondEndRejectsTheLinkInTheSameDirection() {
		ClaimScript.of(CROSSED_VIOLATED).assertViolated(0, "Narrow_narrowA_subsets");
		assertInstanceOf(NoError.class, ClaimScript.broken(CROSSED_VIOLATED, noCheck("Narrow_narrowA_subsets")).orElseThrow());
		assertInstanceOf(NoError.class, ClaimScript.broken(CROSSED_VIOLATED, neverSwapped(CROSSED_VIOLATED)).orElseThrow());
	}

	@Test
	void S5_aRedefinedEndRemovesBothAssociationsAndGivesNoVerdictOnThem() {
		ClaimScript claim = ClaimScript.withExitCode("subsets/redefined-end");
		claim.assertUseAccepts();
		claim.assertPartialPass();
		claim.assertRemoved("Lead", "code", "END_CONSTRAINT");
		claim.assertRemoved("Member", "code", "END_CONSTRAINT");
		LoweredModel lowered = ClaimModels.lowered(Env.resource("subsets/redefined-end.use"), new NoConstants());
		List<String> reasons = lowered.slice().entries().stream().filter(e -> e.element().toString().equals("Member"))
				.flatMap(e -> ((RemovedByCode) e.status()).causes().toList().stream()).filter(r -> r.code() == RefusalCode.END_CONSTRAINT)
				.map(r -> r.message()).toList();
		assertEquals(1, reasons.size(), reasons.toString());
		assertTrue(reasons.get(0).contains("redefines or union on association Member"), reasons.toString());
	}
}
