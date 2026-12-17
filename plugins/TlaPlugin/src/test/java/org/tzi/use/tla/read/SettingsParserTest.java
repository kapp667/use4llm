package org.tzi.use.tla.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.tzi.use.tla.api.Always;
import org.tzi.use.tla.api.At;
import org.tzi.use.tla.api.BasicType;
import org.tzi.use.tla.api.ClassRef;
import org.tzi.use.tla.api.ConcurrentCalls;
import org.tzi.use.tla.api.Fairness;
import org.tzi.use.tla.api.InvariantScope;
import org.tzi.use.tla.api.LeadsTo;
import org.tzi.use.tla.api.OpRef;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.ProcessBody;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.SettingsStep;
import org.tzi.use.tla.api.Settings;
import org.tzi.use.tla.api.View;
import org.tzi.use.tla.api.ActionConstraint;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.UseShell;

/** Claims P1 to P11 and one test per row of the settings table of the spec, section 3. */
class SettingsParserTest {
	/** Slots: M model, C class, O operation op(p), Q query q, I invariant ok. */
	private static String model(String slot, String args) {
		return switch (slot) {
			case "M" -> Models.annotated(args, "", "", "", "");
			case "C" -> Models.annotated("", args, "", "", "");
			case "O" -> Models.annotated("", "", args, "", "");
			case "Q" -> Models.annotated("", "", "", args, "");
			case "I" -> Models.annotated("", "", "", "", args);
			default -> throw new IllegalArgumentException(slot);
		};
	}

	private static Outcome<Settings> parse(String text) {
		return SettingsParser.parse(new Source(Models.compile(text), new NoConstants()), Set.of());
	}

	private static Outcome<Settings> parseFile(Path file) {
		return parse(read(file));
	}

	private static String read(Path file) {
		try {
			return Files.readString(file);
		} catch (IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	// ---- P1 ----

	static Stream<Arguments> validValues() {
		return Stream.of(
				Arguments.of("M", "init=\"C::op\""), Arguments.of("M", "invariants=\"every-state\""),
				Arguments.of("M", "domain_Integer=\"0..5\""), Arguments.of("M", "domain_Integer=\"-1..3\""),
				Arguments.of("M", "domain_Integer=\"1\""), Arguments.of("M", "domain_String=\"'a' 'b' 'z'\""),
				Arguments.of("M", "domain_Boolean=\"true false\""), Arguments.of("M", "bound_Integer=\"0..9\""),
				Arguments.of("M", "checkDeadlock=\"false\""), Arguments.of("M", "checkDeadlock=\"true\""),
				Arguments.of("M", "view=\"C::q\""), Arguments.of("M", "actionConstraint=\"C::q\""),
				Arguments.of("C", "objects=\"2\""), Arguments.of("C", "objects=\"1\", step=\"new\""),
				Arguments.of("C", "objects=\"2\", symmetry=\"true\""),
				Arguments.of("O", "step=\"call\""), Arguments.of("O", "step=\"call\", fair=\"strong\""),
				Arguments.of("O", "step=\"call\", fair=\"weak\", angle=\"true\""), Arguments.of("O", "calls=\"3\""),
				Arguments.of("O", "calls=\"1 reuse\""), Arguments.of("O", "step=\"call\", param_p=\"1..3\""),
				Arguments.of("Q", "property=\"always\""), Arguments.of("Q", "property=\"eventually\""),
				Arguments.of("Q", "property=\"infinitelyOften\""), Arguments.of("Q", "leadsTo=\"r\""),
				Arguments.of("I", "at=\"quiescent\""));
	}

	@ParameterizedTest(name = "{0}: {1}")
	@MethodSource("validValues")
	void P1_everyKeyOfTheTableAcceptsItsValidValue(String slot, String args) {
		Out.ok(parse(model(slot, args)));
	}

	@Test
	void P1_probeConstantsGivesTypedValues() {
		Settings s = Out.ok(parseFile(Env.model("b/probe-constants.use")));
		assertEquals(List.of(0, 1, 2, 3, 4, 5), s.model().domains().get(BasicType.INTEGER).values());
		assertEquals(InvariantScope.EVERY_STATE, s.model().invariants());
		var counter = s.classes().get(new ClassRef("Counter"));
		assertEquals(1, counter.objects().value());
		assertTrue(counter.envCreates());
		assertTrue(s.ops().containsKey(new OpRef(new ClassRef("Counter"), "tick")));
		assertInstanceOf(SettingsStep.class, s.ops().get(new OpRef(new ClassRef("Counter"), "tick")));
	}

	@Test
	void P1_s5GivesTheInitOperationAndFairnessOfEachStep() {
		Settings s = Out.ok(parseFile(Env.model("b/s5-s5.use")));
		assertEquals(Optional.of(new OpRef(new ClassRef("C"), "setup")), s.model().init());
		SettingsStep inc = (SettingsStep) s.ops().get(new OpRef(new ClassRef("C"), "inc"));
		SettingsStep tick = (SettingsStep) s.ops().get(new OpRef(new ClassRef("C"), "tick"));
		assertEquals(Fairness.NONE, inc.fair());
		assertEquals(Fairness.WEAK, tick.fair());
	}

	@Test
	void P1_lockedGivesConcurrentCallsAQuiescentInvariantAndALeadsTo() {
		Settings s = Out.ok(parseFile(Env.model("b/g1-locked.use")));
		ConcurrentCalls calls = (ConcurrentCalls) s.ops().get(new OpRef(new ClassRef("Bank"), "transfer"));
		assertEquals(2, calls.records());
		assertTrue(calls.reuse());
		assertEquals(Fairness.WEAK, calls.fair());
		assertEquals(List.of(-1, 1), calls.params().get("amount").values());
		var at = s.invariants().entrySet().stream().filter(e -> e.getKey().endsWith("total")).findFirst().orElseThrow();
		assertEquals(At.QUIESCENT, at.getValue().at());
		var other = s.invariants().entrySet().stream().filter(e -> e.getKey().endsWith("atMostOne")).findFirst();
		assertTrue(other.isEmpty() || other.get().getValue().at() == At.EVERY_STATE);
		assertEquals(1, s.properties().stream().filter(LeadsTo.class::isInstance).count());
	}

	@Test
	void P1_aProcessOperationTakesItsFairnessFromTheModelNotFromAnAnnotation() {
		Settings s = Out.ok(parseFile(Env.model("b/u9a-loop.use")));
		ProcessBody body = (ProcessBody) s.ops().get(new OpRef(new ClassRef("Inc"), "run"));
		assertEquals(Fairness.WEAK, body.fair());
	}

	@Test
	void P1_aDomainOfStringsAndAParameterDomainAreTyped() {
		Settings s = Out.ok(parse(model("M", "domain_String=\"'a' 'b' 'z'\"")));
		assertEquals(List.of("a", "b", "z"), s.model().domains().get(BasicType.STRING).values());
		Settings t = Out.ok(parse(model("O", "step=\"call\", param_p=\"-1 1\"")));
		SettingsStep step = (SettingsStep) t.ops().get(new OpRef(new ClassRef("C"), "op"));
		assertEquals(List.of(-1, 1), step.params().get("p").values());
		Settings d = Out.ok(parse(model("M", "checkDeadlock=\"false\"")));
		assertEquals(java.util.Optional.of(false), d.model().checkDeadlock());
		Settings q = Out.ok(parse(model("Q", "property=\"always\"")));
		assertInstanceOf(Always.class, q.properties().get(0));
	}

	@Test
	void L13_checkDeadlockIsEmptyWhenAbsentAndHoldsTheGivenValueOtherwise() {
		assertEquals(java.util.Optional.empty(), Out.ok(parse(model("M", ""))).model().checkDeadlock());
		assertEquals(java.util.Optional.of(true), Out.ok(parse(model("M", "checkDeadlock=\"true\""))).model().checkDeadlock());
		assertEquals(java.util.Optional.of(false), Out.ok(parse(model("M", "checkDeadlock=\"false\""))).model().checkDeadlock());
	}

	// ---- refusals ----

	static Stream<Arguments> refusals() {
		return Stream.of(
				// P2
				Arguments.of("C", "colour=\"red\"", RefusalCode.SETTING_UNKNOWN_KEY, "colour", "C"),
				Arguments.of("M", "colour=\"red\"", RefusalCode.SETTING_UNKNOWN_KEY, "colour", "M"),
				// P3
				Arguments.of("C", "objects=\"0\"", RefusalCode.SETTING_BAD_VALUE, "objects", "C"),
				Arguments.of("C", "objects=\"-2\"", RefusalCode.SETTING_BAD_VALUE, "objects", "C"),
				Arguments.of("C", "objects=\"x\"", RefusalCode.SETTING_BAD_VALUE, "objects", "C"),
				Arguments.of("O", "calls=\"0\"", RefusalCode.SETTING_BAD_VALUE, "calls", "C::op"),
				Arguments.of("O", "calls=\"2 again\"", RefusalCode.SETTING_BAD_VALUE, "calls", "C::op"),
				Arguments.of("O", "step=\"call\", fair=\"medium\"", RefusalCode.SETTING_BAD_VALUE, "fair", "C::op"),
				Arguments.of("M", "domain_Integer=\"3..1\"", RefusalCode.SETTING_BAD_VALUE, "domain_Integer", "M"),
				Arguments.of("M", "domain_Integer=\"\"", RefusalCode.SETTING_BAD_VALUE, "domain_Integer", "M"),
				Arguments.of("M", "domain_Integer=\"'a'\"", RefusalCode.SETTING_BAD_VALUE, "domain_Integer", "M"),
				Arguments.of("M", "bound_Integer=\"3..1\"", RefusalCode.SETTING_BAD_VALUE, "bound_Integer", "M"),
				Arguments.of("I", "at=\"never\"", RefusalCode.SETTING_BAD_VALUE, "at", "ok"),
				Arguments.of("M", "checkDeadlock=\"no\"", RefusalCode.SETTING_BAD_VALUE, "checkDeadlock", "M"),
				Arguments.of("M", "invariants=\"sometimes\"", RefusalCode.SETTING_BAD_VALUE, "invariants", "M"),
				Arguments.of("Q", "property=\"sometimes\"", RefusalCode.SETTING_BAD_VALUE, "property", "C::q"),
				Arguments.of("C", "step=\"old\", objects=\"1\"", RefusalCode.SETTING_BAD_VALUE, "step", "C"),
				Arguments.of("C", "step=\"new\"", RefusalCode.SETTING_BAD_VALUE, "step", "C"),
				Arguments.of("C", "symmetry=\"false\", objects=\"2\"", RefusalCode.SETTING_BAD_VALUE, "symmetry", "C"),
				Arguments.of("C", "symmetry=\"true\"", RefusalCode.SETTING_BAD_VALUE, "symmetry", "C"),
				Arguments.of("O", "step=\"jump\"", RefusalCode.SETTING_BAD_VALUE, "step", "C::op"),
				Arguments.of("O", "step=\"call\", angle=\"no\"", RefusalCode.SETTING_BAD_VALUE, "angle", "C::op"),
				Arguments.of("M", "view=\"n > 1\"", RefusalCode.SETTING_BAD_VALUE, "view", "M"),
				Arguments.of("M", "actionConstraint=\"n' > 1\"", RefusalCode.SETTING_BAD_VALUE, "actionConstraint", "M"),
				// P4
				Arguments.of("O", "objects=\"1\"", RefusalCode.SETTING_WRONG_ELEMENT, "objects", "C::op"),
				Arguments.of("I", "fair=\"weak\"", RefusalCode.SETTING_WRONG_ELEMENT, "fair", "ok"),
				Arguments.of("M", "objects=\"1\"", RefusalCode.SETTING_WRONG_ELEMENT, "objects", "M"),
				Arguments.of("M", "domain_C=\"1..2\"", RefusalCode.SETTING_WRONG_ELEMENT, "domain_C", "M"),
				Arguments.of("Q", "step=\"call\"", RefusalCode.SETTING_WRONG_ELEMENT, "step", "C::q"),
				Arguments.of("Q", "calls=\"2\"", RefusalCode.SETTING_WRONG_ELEMENT, "calls", "C::q"),
				Arguments.of("O", "angle=\"true\"", RefusalCode.SETTING_WRONG_ELEMENT, "angle", "C::op"),
				Arguments.of("O", "property=\"always\"", RefusalCode.SETTING_WRONG_ELEMENT, "property", "C::op"),
				// P5
				Arguments.of("M", "init=\"C::nope\"", RefusalCode.SETTING_UNRESOLVED, "init", "M"),
				Arguments.of("M", "view=\"C::nope\"", RefusalCode.SETTING_UNRESOLVED, "view", "M"),
				Arguments.of("O", "step=\"call\", param_q=\"1 2\"", RefusalCode.SETTING_UNRESOLVED, "param_q", "C::op"),
				Arguments.of("Q", "leadsTo=\"nope\"", RefusalCode.SETTING_UNRESOLVED, "leadsTo", "C::q"),
				// P6
				Arguments.of("O", "step=\"call\", calls=\"2\"", RefusalCode.SETTING_TWO_ROLES, "", "C::op"),
				// P7, with a pool so that only the fairness is wrong
				Arguments.of("C", "objects=\"1\", step=\"new\", fair=\"weak\"", RefusalCode.FAIR_ON_CREATION, "", "C"),
				// P9
				Arguments.of("O", "contract=\"true\"", RefusalCode.SETTING_UNSUPPORTED, "contract", "C::op"),
				Arguments.of("I", "skip=\"true\"", RefusalCode.SETTING_UNSUPPORTED, "skip", "ok"),
				Arguments.of("M", "refines=\"atomic\"", RefusalCode.SETTING_UNSUPPORTED, "refines", "M"),
				Arguments.of("M", "invariants=\"after-calls\"", RefusalCode.SETTING_UNSUPPORTED, "invariants", "M"),
				Arguments.of("M", "invariants=\"after C::op\"", RefusalCode.SETTING_UNSUPPORTED, "invariants", "M"),
				Arguments.of("M", "domain_Real=\"0..1\"", RefusalCode.SETTING_UNSUPPORTED, "domain_Real", "M"),
				Arguments.of("C", "domain=\"x\"", RefusalCode.SETTING_UNSUPPORTED, "domain", "C"),
				Arguments.of("O", "step=\"new call\"", RefusalCode.SETTING_UNSUPPORTED, "step", "C::op"));
	}

	@ParameterizedTest(name = "{0}: {1} gives {2}")
	@MethodSource("refusals")
	void P2toP9_eachRefusalNamesItsCodeItsKeyAndItsElement(String slot, String args, RefusalCode code, String key, String element) {
		Refusal r = Out.onlyRefusal(parse(model(slot, args)));
		assertEquals(code, r.code());
		assertTrue(r.site().element().endsWith(element), () -> "element " + r.site().element() + " should end with " + element);
		assertTrue(r.message().contains(key), () -> "message should name '" + key + "': " + r.message());
	}

	// ---- U14 S9: a key on any element that no key row names ----

	static Stream<Arguments> keysOnElementsWithNoKeyRow() {
		return Stream.of(
				Arguments.of("attr", "Counter::n", "an attribute"),
				Arguments.of("pre", "Counter::tick::below", "a precondition"),
				Arguments.of("post", "Counter::tick::p", "a postcondition"),
				Arguments.of("assoc", "Self", "an association"),
				Arguments.of("end", "Self::a", "an association end"),
				Arguments.of("enum", "Color", "an enumeration"));
	}

	@ParameterizedTest(name = "fair on {2} is refused at {1}")
	@MethodSource("keysOnElementsWithNoKeyRow")
	void U14_S9_aKeyOnAnElementThatNoKeyRowNamesIsRefusedAtThatElement(String probe, String site, String kind) {
		var model = Models.compile(Env.resource("models/u14-a238" + probe + ".use"));
		Refusal r = Out.onlyRefusal(ReadTestPort.read(Optional.of(model), new NoConstants(), Set.of()));
		assertEquals(RefusalCode.SETTING_WRONG_ELEMENT, r.code(), r.toString());
		assertEquals(site, r.site().element());
		assertTrue(r.message().contains("'fair' is not allowed on " + kind), r.message());
	}

	@Test
	void P6_aProcessOperationWithStepCallOrFairHasTwoRoles() {
		for (String args : List.of("step=\"call\"", "fair=\"weak\"")) {
			Refusal r = Out.onlyRefusal(parse(Models.withProcess("", args)));
			assertEquals(RefusalCode.SETTING_TWO_ROLES, r.code());
			assertEquals("C::run", r.site().element());
		}
	}

	@Test
	void P8_aMapParameterOfAStepIsRefusedAndNamed() {
		Refusal r = Out.onlyRefusal(parse(Models.withMapParameter("step=\"call\"")));
		assertEquals(RefusalCode.MAP_PARAMETER, r.code());
		assertEquals("C::op", r.site().element());
		assertTrue(r.message().contains("'m'"), r.message());
	}

	@Test
	void P10_threeBadKeysGiveThreeRefusalsInOneRefused() {
		String text = Models.annotated("checkDeadlock=\"no\"", "colour=\"red\"", "calls=\"0\"", "", "");
		var refusals = Out.refusals(parse(text));
		assertEquals(3, refusals.size(), refusals.toString());
		assertEquals(Set.of(RefusalCode.SETTING_BAD_VALUE, RefusalCode.SETTING_UNKNOWN_KEY), Out.codes(parse(text)));
	}

	@Test
	void P10_theShellPrintsOneLinePerRefusalWithTheTemplateText() throws IOException {
		Path dir = Env.tempDir("p10");
		Path file = Files.writeString(dir.resolve("bad.use"),
				Models.annotated("checkDeadlock=\"no\"", "colour=\"red\"", "calls=\"0\"", "", ""));
		var run = UseShell.run(dir, Optional.of(file), false, "tla out");
		assertEquals(1, run.matching("tla: SETTING_UNKNOWN_KEY C: unknown @tla key 'colour'").size(), run.transcript());
		assertEquals(2, run.matching("tla: SETTING_BAD_VALUE ").size(), run.transcript());
		assertEquals(3, run.matching("tla: ").size(), run.transcript());
		assertEquals(2, UseShell.exitCode(dir, file, "tla out"));
	}

	@Test
	void P11_viewAndActionConstraintNameAQueryAndTheReadAcceptsThem() throws IOException {
		String text = read(Env.model("b/s5-s5.use")).replace("@tla(init=\"C::setup\")",
				"@tla(init=\"C::setup\", view=\"C::watch\", actionConstraint=\"C::watch\")")
				.replace("  setup()", "  watch() : Boolean = self.n < 2\n\n  setup()");
		Settings view = Out.ok(parse(text.replace(", actionConstraint=\"C::watch\"", "")));
		assertEquals(new OpRef(new ClassRef("C"), "watch"), ((View) view.model().reduction().orElseThrow()).query());
		Settings action = Out.ok(parse(text.replace(", view=\"C::watch\"", "")));
		assertEquals(new OpRef(new ClassRef("C"), "watch"), ((ActionConstraint) action.model().reduction().orElseThrow()).query());
		var read = ReadTestPort.read(Optional.of(Models.compile(text.replace(", actionConstraint=\"C::watch\"", ""))),
				new NoConstants(), Set.of());
		Out.ok(read);
	}
}
