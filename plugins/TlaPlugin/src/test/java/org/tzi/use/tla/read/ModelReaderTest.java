package org.tzi.use.tla.read;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.tzi.use.main.Session;
import org.tzi.use.tla.api.Ok;
import org.tzi.use.tla.api.Outcome;
import org.tzi.use.tla.api.Refusal;
import org.tzi.use.tla.api.RefusalCode;
import org.tzi.use.tla.api.LoweredModel;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Models;
import org.tzi.use.tla.support.Out;
import org.tzi.use.uml.ocl.value.IntegerValue;
import org.tzi.use.uml.sys.MSystem;

/** Claims a-17 and b-7 in process, and the U1 form of Lowering. */
class ModelReaderTest {
	private static final String TWO_CONSTANTS = "model L\nconstants\n  A : Integer\n  B : Integer\nclass C\nattributes\n  n : Integer init: 0\nend\n";

	@Test
	void a17_noModelIsRefusedWithNoElement() {
		Out.assertRefused(ReadTestPort.read(Optional.empty(), new NoConstants(), Set.of()), RefusalCode.NO_MODEL, "-");
		assertEquals("no model is loaded", Out.onlyRefusal(Source.of(Optional.empty(), new NoConstants(), Set.of())).message());
	}

	@Test
	void a17_disablingTheRuleRemovesTheRefusal() {
		Outcome<LoweredModel> read = ReadTestPort.read(Optional.empty(), new NoConstants(), Set.of(RefusalCode.NO_MODEL));
		assertTrue(read instanceof Ok || !Out.codes(read).contains(RefusalCode.NO_MODEL), read.toString());
	}

	@Test
	void b7_constantsWithoutValuesAreRefusedNamingThemInOrder() {
		var model = Models.compile(Env.model("b/probe-constants.use"));
		Refusal r = Out.onlyRefusal(ReadTestPort.read(Optional.of(model), new NoConstants(), Set.of()));
		assertEquals(RefusalCode.CONSTANTS_UNSET, r.code());
		assertEquals("ConstProbe", r.site().element());
		assertEquals("constants without values: N, K. Set them with the constants command, which sets none when it reports an error", r.message());
	}

	@Test
	void b7_aPartialValuationNamesOnlyTheMissingConstants() {
		var model = Models.compile(TWO_CONSTANTS);
		Refusal r = Out.onlyRefusal(Source.of(Optional.of(model), new Valued(Map.of("A", IntegerValue.valueOf(1))), Set.of()));
		assertEquals(RefusalCode.CONSTANTS_UNSET, r.code());
		assertEquals("constants without values: B. Set them with the constants command, which sets none when it reports an error", r.message());
	}

	@Test
	void b7_aCompleteValuationPassesAndTheDisabledRuleLetsAGuessThrough() {
		var model = Models.compile(TWO_CONSTANTS);
		Valued full = new Valued(Map.of("A", IntegerValue.valueOf(1), "B", IntegerValue.valueOf(2)));
		Out.ok(Source.of(Optional.of(model), full, Set.of()));
		Outcome<LoweredModel> read = ReadTestPort.read(Optional.of(model), new NoConstants(), Set.of(RefusalCode.CONSTANTS_UNSET));
		assertFalse(read instanceof org.tzi.use.tla.api.Refused<LoweredModel> && Out.codes(read).contains(RefusalCode.CONSTANTS_UNSET));
	}

	@Test
	void modelReader_readsTheSessionAndNamesTheModelOnlyWhenOneIsLoaded() {
		Session session = new Session();
		assertEquals(Optional.empty(), ModelReader.modelName(session));
		Out.assertRefused(ModelReader.read(session), RefusalCode.NO_MODEL, "-");
		session.setSystem(new MSystem(Models.compile(Env.model("b/probe-constants.use"))));
		assertEquals(Optional.of("ConstProbe"), ModelReader.modelName(session));
		Out.assertRefused(ModelReader.read(session), RefusalCode.CONSTANTS_UNSET, "ConstProbe");
	}

	@Test
	void lowering_aModelWithNoClassIsAnEmptySliceWithNoElement() {
		Out.assertRefused(ReadTestPort.read(Optional.of(Models.compile("model Empty\n")), new NoConstants(), Set.of()), RefusalCode.EMPTY_SLICE, "-");
	}
	@Test
	void lowering_lowersIntegerConstantsAndAClassWithAnInitializedAttribute() {
		var model = Models.compile("model L\nconstants\n  A : Integer\n  B : Integer\n\n@tla(objects=\"1\")\nclass C\nattributes\n  n : Integer init: 0\nend\n");
		Valued full = new Valued(Map.of("A", IntegerValue.valueOf(1), "B", IntegerValue.valueOf(2)));
		Out.ok(ReadTestPort.read(Optional.of(model), full, Set.of()));
	}

	@Test
	void lowering_slicesEveryElementU3StillRefusesInModelOrder() {
		var model = Models.compile("model L\nconstants\n  A : Integer\nenum E { e1 }\n\n@tla(objects=\"1\")\nclass C\nattributes\n  n : Integer init: 0\n"
				+ "  d : Integer derive: self.n + 1\nend\n\n@tla(objects=\"1\")\nclass D\nattributes\n  r : Real\nend\n");
		Valued full = new Valued(Map.of("A", IntegerValue.valueOf(1)));
		Outcome<LoweredModel> read = ReadTestPort.read(Optional.of(model), full, Set.of());
		var entries = Out.ok(read).slice().entries().stream().filter(e -> !(e.status() instanceof org.tzi.use.tla.api.Translated)).toList();
		assertEquals(List.of("E", "C::d", "D::r"), entries.stream().map(e -> e.element().toString()).toList(), "enums, then each class in declaration order");
		assertEquals(new org.tzi.use.tla.api.Omitted(org.tzi.use.tla.api.OmitReason.DEAD_DECLARATION), entries.get(0).status());
		assertEquals(RefusalCode.DERIVED_ATTRIBUTE, ((org.tzi.use.tla.api.RemovedByCode) entries.get(1).status()).causes().head().code());
		assertEquals(RefusalCode.REAL_TYPE, ((org.tzi.use.tla.api.RemovedByCode) entries.get(2).status()).causes().head().code());
	}
}
