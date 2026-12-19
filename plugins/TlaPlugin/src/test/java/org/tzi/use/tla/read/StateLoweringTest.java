package org.tzi.use.tla.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.api.Ir;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Out;
import org.tzi.use.tla.support.Steps;

/** Claims C2 to C5 of the U18a spec, and C2' to C4' of its round 2: the domain of a settings step's parameter, through ReadTestPort. */
class StateLoweringTest {
	private static final String NO_DOMAIN = "a parameter of a settings step with no domain: ";

	private static Outcome<LoweredModel> read(String model) {
		return Steps.read(Env.resource("models/" + model));
	}

	/** The call step of Lamp::set. Reading must not refuse it: the removal's message is the failure when it does. */
	private static Ir.CallStep lampSet(String model) {
		LoweredModel lowered = Out.ok(read(model));
		List<List<String>> removed = lowered.slice().entries().stream()
				.filter(e -> e.status() instanceof org.tzi.use.tla.api.RemovedByCode)
				.flatMap(e -> ((org.tzi.use.tla.api.RemovedByCode) e.status()).causes().toList().stream()).map(Refusal::args).toList();
		assertEquals(List.of(), removed, "Lamp::set is read, nothing is removed");
		return lowered.model().actions().stream().filter(a -> a instanceof Ir.CallStep).map(a -> (Ir.CallStep) a)
				.filter(c -> c.op().toString().equals("Lamp::set")).findFirst().orElseThrow();
	}

	private static Ir.Expr bools(boolean... values) {
		List<Ir.Expr> elements = new java.util.ArrayList<>();
		for (boolean v : values) {
			elements.add(new Ir.BoolLit(v));
		}
		return new Ir.SetLit(elements);
	}

	/** The domain of a Boolean parameter with no setting: every value USE accepts, the undefined one last. */
	private static Ir.Expr boolsAndUndef() {
		return new Ir.SetLit(List.of(new Ir.BoolLit(false), new Ir.BoolLit(true), new Ir.UndefLit()));
	}

	@Test
	void C2_aBooleanParameterWithNoSettingRangesOverFalseTrueAndUndef() {
		Ir.CallStep set = lampSet("u18a-bool-only.use");
		assertEquals(List.of("b"), List.copyOf(set.params().keySet()));
		assertEquals(boolsAndUndef(), set.params().get("b"));
	}

	@Test
	void C3_aBooleanParameterNarrowedBySettingRangesOverThatValueOnly() {
		Ir.CallStep set = lampSet("u18a-bool-narrow.use");
		assertEquals(List.of("b"), List.copyOf(set.params().keySet()));
		assertEquals(bools(true), set.params().get("b"));
	}

	@Test
	void C3_aDomainBooleanModelSettingNarrowsABooleanParameterTheSameWay() {
		Ir.CallStep set = lampSet("u18a-bool-domain.use");
		assertEquals(bools(true), set.params().get("b"));
	}

	@Test
	void C4_theParametersKeepTheDeclarationOrderOfTheOperation() {
		Ir.CallStep set = lampSet("u18a-bool-int.use");
		assertEquals(List.of("b", "k"), List.copyOf(set.params().keySet()));
		assertEquals(boolsAndUndef(), set.params().get("b"));
		assertEquals(new Ir.SetLit(List.of(new Ir.IntLit(1))), set.params().get("k"));
	}

	/** Declared as (x, a): neither alphabetical order nor a HashMap's order of the two keys. */
	@Test
	void C4_theParametersKeepTheDeclarationOrderWhenItIsNotTheAlphabeticalOrder() {
		LoweredModel lowered = Out.ok(read("u18a-order.use"));
		Ir.CallStep put = lowered.model().actions().stream().filter(a -> a instanceof Ir.CallStep).map(a -> (Ir.CallStep) a)
				.filter(c -> c.op().toString().equals("Lamp::put")).findFirst().orElseThrow();
		assertEquals(List.of("x", "a"), List.copyOf(put.params().keySet()));
		assertEquals(boolsAndUndef(), put.params().get("x"));
		assertEquals(boolsAndUndef(), put.params().get("a"));
	}

	private static void assertNoDomain(String model, String param) {
		Refusal removed = Steps.find(read(model), RefusalCode.UNKNOWN_MODEL_ELEMENT, "Lamp::set");
		assertNotNull(removed, "Lamp::set is removed for a parameter with no domain");
		assertEquals(List.of(NO_DOMAIN + param + " of Lamp::set"), removed.args());
	}

	@Test
	void C5_anIntegerParameterWithNoDomainIsStillRefusedWhenABooleanParameterComesFirst() {
		assertNoDomain("u18a-bool-param.use", "k");
	}

	@Test
	void C5_anIntegerParameterWithNoDomainIsStillRefused() {
		assertNoDomain("u18a-int-param.use", "b");
	}
}
