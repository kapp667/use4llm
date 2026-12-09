package org.tzi.use.tla.tlc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.AssumptionFalse;
import org.tzi.use.tla.api.EvaluationError;
import org.tzi.use.tla.api.TlcRunOptions;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Specs;

/** Claims T1 and T2: TlcRunner reads an assumption failure and an Assert failure into typed verdicts. */
class TlcRunnerStepsTest {
	private static final TlcRunOptions OPTIONS = new TlcRunOptions(false, 120);

	@Test
	void T1_aFalseAssumeGivesTheNameOfTheAssumeOnTheLineTlcReports() {
		Path dir = Env.tempDir("t1");
		TlcVerdict verdict = Out.ok(TlcRunner.check(Specs.fromResource(dir, "AssumeFalse"), Env.tlcJar(), OPTIONS));
		assertEquals(new AssumptionFalse("Positive"), verdict);
	}

	@Test
	void T2_aFailingAssertGivesTheMessageOfItsSecondArgument() {
		Path dir = Env.tempDir("t2");
		TlcVerdict verdict = Out.ok(TlcRunner.check(Specs.fromResource(dir, "AssertFails"), Env.tlcJar(), OPTIONS));
		EvaluationError error = (EvaluationError) verdict;
		assertEquals("Counter::probe: assertion 'x is not zero' failed", error.message());
		assertTrue(error.trace().size() >= 1);
	}
}
