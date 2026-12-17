package org.tzi.use.tla.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Deadlock;
import org.tzi.use.tla.api.GeneratedSpec;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.NoError;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.PropertyViolated;
import org.tzi.use.tla.api.TlcVerdict;
import org.tzi.use.tla.core.CoreTestPort;
import org.tzi.use.tla.core.Program;
import org.tzi.use.tla.read.NoConstants;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;

/**
 * Claims C1 to C7 of the U4 spec, on TLC's verdict for the generated spec of each model, and the mutants of the claims.
 * C8 is in TlcRunnerTest, C10 in LivenessShellTest, and C9 is every other test of the plugin.
 */
class LivenessClaimsTest {
	private static final List<CoverageRow> ROWS = ClaimParser.parse(Env.resource("coverage.tsv"));
	private static final Set<UnitId> CLOSED = ClaimParser.closedUnits(Env.resource("closed-units.txt"));

	private static LoweredModel resource(String file) {
		return ClaimModels.lowered(Env.resource("models/" + file), new NoConstants());
	}

	private static LoweredModel handover(String relative) {
		return ClaimModels.lowered(ClaimModels.handoverText(relative), new NoConstants());
	}

	/** TLC's verdict on the plugin's spec, or a failure that names the refusal of the stage. */
	private static TlcVerdict verdict(LoweredModel model, Optional<Mutation> mutant) {
		Outcome<Program> planned = CoreTestPort.plan(model, Set.of());
		if (!(planned instanceof Ok<Program>)) {
			fail("the plan is refused: " + Out.refusals(planned));
		}
		return StepRun.verdict(model, mutant).orElseThrow(() -> new AssertionError("a stage refused the model with the mutant " + mutant));
	}

	private static TlcVerdict verdict(LoweredModel model) {
		return verdict(model, Optional.empty());
	}

	private static Optional<Mutation> mutation(String name) {
		return Optional.of(ClaimHarness.mutation(name));
	}

	private static void assertNoError(TlcVerdict verdict, long distinct) {
		NoError ok = assertInstanceOf(NoError.class, verdict, verdict.toString());
		assertEquals(distinct, ok.distinct());
	}

	private static void assertPropertyViolated(String name, TlcVerdict verdict) {
		PropertyViolated violated = assertInstanceOf(PropertyViolated.class, verdict, verdict.toString());
		assertEquals(name, violated.name());
	}

	private static LiveClaim claim(String id) {
		CoverageRow row = ROWS.stream().filter(r -> r.id().value().equals(id)).findFirst().orElseThrow();
		assertTrue(CoverageCheck.isLive(row, CLOSED), id + " is live");
		return new AllClaims().apply(row);
	}

	private static void assertClaimKillsItsMutant(String id, String mutation) {
		LiveClaim claim = claim(id);
		assertTrue(claim.holds(Optional.empty()), id + " holds on the plugin");
		assertFalse(claim.holds(mutation(mutation)), id + " fails on " + mutation);
	}

	@Test
	void C1_aFlipThatChangesTheStateSatisfiesItsAngleProperty() {
		assertNoError(verdict(resource("s5-flip-angle-flip.use")), 2);
		assertClaimKillsItsMutant("b-21", "AngleDropped");
	}

	@Test
	void C2_aNoopThatNeverChangesTheStateViolatesItsAngleProperty() {
		LoweredModel noop = resource("s5-flip-angle-noop.use");
		assertPropertyViolated("Angle_C_noop", verdict(noop));
		assertInstanceOf(NoError.class, verdict(noop, mutation("AngleDropped")));
	}

	@Test
	void C3_aTickThatStopsChangingTheStateViolatesItsAngleProperty() {
		LoweredModel tick = resource("s5-s5-angle.use");
		assertPropertyViolated("Angle_C_tick", verdict(tick));
		assertClaimKillsItsMutant("b-22", "AngleDropped");
		assertInstanceOf(NoError.class, verdict(tick, mutation("AngleDropped")));
	}

	@Test
	void C4_withoutCheckDeadlockOnlyTheSettingsStepsAreExplored() {
		LoweredModel base = handover("b/s5-s5.use");
		assertNoError(verdict(base), 9);
		assertNoError(verdict(base, mutation("DeadlockOff")), 9);
	}

	@Test
	void C5_checkDeadlockReportsTheDeadlockAndItsLastState() {
		LoweredModel model = resource("s5-s5-deadlock.use");
		Deadlock deadlock = assertInstanceOf(Deadlock.class, verdict(model));
		var last = deadlock.trace().get(deadlock.trace().size() - 1).values();
		assertEquals("(C_1 :> 2)", last.get("C_n").trim());
		assertEquals("(C_1 :> 2)", last.get("C_k").trim());
		assertInstanceOf(NoError.class, verdict(model, mutation("DeadlockOff")));
		assertClaimKillsItsMutant("b-23", "DeadlockOff");
	}

	@Test
	void C6_aWeaklyFairStepProvesAlwaysEventuallyAndLeadsTo() {
		LoweredModel model = handover("b/e1-counter.use");
		GeneratedSpec spec = StepRun.emit(model, Optional.empty()).orElseThrow(() -> new AssertionError("a stage refused e1-counter.use"));
		List<String> cfg = spec.cfg().lines().map(String::strip).toList();
		assertTrue(cfg.containsAll(List.of("PROPERTY Always_Counter_inRange", "PROPERTY Eventually_Counter_isTwo",
				"PROPERTY LeadsTo_Counter_isZero_isTwo", "CHECK_DEADLOCK FALSE")), spec.cfg());
		assertTrue(spec.main().tla().contains("Spec == Init /\\ [][Next]_vars /\\ WF_vars(Counter_inc)"), spec.main().tla());
		assertNoError(verdict(model), 4);
		TlcVerdict unfair = verdict(model, mutation("FairnessDropped"));
		assertInstanceOf(PropertyViolated.class, unfair, unfair.toString());
		assertClaimKillsItsMutant("b-30", "FairnessDropped");
	}

	@Test
	void C7_aPropertyThatTheModelCannotMeetIsViolated() {
		LoweredModel three = resource("e1-counter-three.use");
		assertPropertyViolated("Eventually_Counter_isThree", verdict(three));
		assertNotEquals(verdict(three), verdict(three, mutation("PreconditionWidened")));
		assertClaimKillsItsMutant("b-32", "PreconditionWidened");
	}

	/** U14 S13 (#213 item 3): a mutant whose TLC run fails is an error of the claim, not a kill. */
	@Test
	void U14_S13_aMutantWhoseTlcRunFailsFailsTheClaimInsteadOfKillingTheMutant() {
		LiveClaim claim = claim("b-30");
		assertTrue(claim.holds(Optional.empty()), "b-30 holds on the plugin");
		assertThrows(AssertionError.class, () -> claim.holds(Optional.of(ExprChanges.stringForNumber())));
	}
}
