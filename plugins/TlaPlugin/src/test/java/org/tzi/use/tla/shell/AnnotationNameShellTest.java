package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.tzi.use.tla.shell.CounterModel.counter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.tzi.use.tla.shell.PluginBatch.Case;
import org.tzi.use.tla.shell.PluginBatch.Result;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims PS-1, PS-2, PS-4 and PS-15, in the real USE shell: an annotation whose name is close to tla, one that holds a
 * setting of the plugin or a misspelled key of one, and a tla annotation with no key are refused. Every other annotation
 * is left alone.
 */
class AnnotationNameShellTest {
	private static final String NOT_READ = "SETTING_NOT_READ";

	private record Refusal(String id, String model, String site, String message) {
	}

	private static final List<Refusal> REFUSALS = new ArrayList<>();
	/** Models that are not refused: each carries one annotation the plugin has no reason to read. */
	private static final Map<String, String> ALONE = Map.ofEntries(
			// names two edits away from tla, or a swap of letters that are not neighbors
			Map.entry("name-at", counter().add("done", "@at(x=\"1\")").text()),
			Map.entry("name-lt", counter().add("done", "@lt(x=\"1\")").text()),
			Map.entry("name-alt", counter().add("done", "@alt(x=\"1\")").text()),
			Map.entry("name-ltl", counter().add("done", "@ltl(x=\"1\")").text()),
			Map.entry("name-talc", counter().add("done", "@talc(x=\"1\")").text()),
			Map.entry("name-xxtla", counter().add("done", "@xxtla(x=\"1\")").text()),
			// keys of the plugin with a value or on an element that its table does not accept
			Map.entry("class-key-on-query", counter().add("done", "@probe(objects=\"1\")").text()),
			Map.entry("operation-key-on-query", counter().add("done", "@probe(step=\"call\")").text()),
			Map.entry("query-key-on-class", counter().add("class", "@probe(property=\"eventually\")").text()),
			Map.entry("bad-value", counter().add("class", "@probe(objects=\"0\")").text()),
			Map.entry("init-of-a-query", counter().add("model", "@probe(init=\"C::done\")").text()),
			Map.entry("unresolved-name", counter().add("done", "@probe(leadsTo=\"nope\")").text()));

	/** An annotation with a key that is near a setting, on a model and element where the plugin has no reason to read it. */
	private record NearMiss(String id, String site, String keys, String model) {
	}

	private static final List<NearMiss> NEAR_MISSES = new ArrayList<>();

	private static Map<String, Result> results;

	private static void refuse(String group, String site, CounterModel model, String message) {
		REFUSALS.add(new Refusal(group + "-" + REFUSALS.size(), model.text(), site, message));
	}

	private static String misspelledKey(String name, String written, String known) {
		return "annotation '@" + name + "' holds the key '" + written + "', which is close to '" + known
				+ "', a setting that the plugin reads in '@tla' only";
	}

	/** The element of a slot of the counter model, as the plugin names it. */
	private static String site(String slot) {
		return switch (slot) {
			case "model" -> "M";
			case "class" -> "C";
			case "done" -> "C::done";
			case "inc" -> "C::inc";
			case "invariant" -> "C::ok";
			default -> throw new IllegalArgumentException(slot);
		};
	}

	/** done loses its own annotation, as a user who misspells it does. Every other element keeps its own. */
	private static CounterModel annotated(CounterModel model, String slot, String annotation) {
		return slot.equals("done") ? model.put(slot, annotation) : model.add(slot, annotation);
	}

	private static void misspelled(CounterModel model, String slot, String written, String value, String known) {
		refuse("key", site(slot), annotated(model, slot, "@atl(" + written + "=\"" + value + "\")"),
				misspelledKey("atl", written, known));
	}

	private static void ordered(String slot, String keys, String written, String known) {
		refuse("order", site(slot), annotated(counter(), slot, "@atl(" + keys + ")"), misspelledKey("atl", written, known));
	}

	private static void nearMiss(CounterModel model, String slot, String keys) {
		NEAR_MISSES.add(new NearMiss("near-" + NEAR_MISSES.size(), site(slot), keys,
				annotated(model, slot, "@atl(" + keys + ")").text()));
	}

	private static void close(String name, String keys) {
		String id = "close-" + REFUSALS.size();
		REFUSALS.add(new Refusal(id, counter().put("done", "@" + name + "(" + keys + ")").text(), "C::done",
				"annotation '@" + name + "' is close to '@tla', the one annotation that the plugin reads"));
	}

	private static void holds(String name, String setting, String site, CounterModel model) {
		String id = "holds-" + REFUSALS.size();
		REFUSALS.add(new Refusal(id, model.text(), site,
				"annotation '@" + name + "' holds the setting " + setting + ", which the plugin reads in '@tla' only"));
	}

	private static void empty(String site, CounterModel model) {
		String id = "empty-" + REFUSALS.size();
		REFUSALS.add(new Refusal(id, model.text(), site, "annotation '@tla' holds no setting"));
	}

	static {
		for (String name : List.of("tal", "TLA", "Tla", "tl", "la", "ta", "tlaa", "tla_", "tlc", "tlap", "tlaplus", "TLAPlus",
				"lta", "tea", "xtla", "atla", "tlb")) {
			close(name, "property=\"eventually\"");
		}
		close("tal", "");
		// The keys do not matter.
		close("TLA", "x=\"1\"");
		String eventually = "property=\"eventually\"";
		holds("atl", eventually, "C::done", counter().put("done", "@atl(property=\"eventually\")"));
		holds("Monitor", eventually, "C::done", counter().put("done", "@Monitor(property=\"eventually\")"));
		// With several settings the message names the first in alphabetical order.
		holds("atl", "leadsTo=\"done\"", "C::done", counter().put("done", "@atl(property=\"eventually\", leadsTo=\"done\")"));
		// A key that is no setting comes first in the alphabet and is not named.
		holds("atl", eventually, "C::done", counter().put("done", "@atl(name=\"x\", property=\"eventually\")"));
		holds("x", "init=\"C::start\"", "M", counter().add("model", "@x(init=\"C::start\")"));
		holds("x", "objects=\"2\"", "C", counter().add("class", "@x(objects=\"2\")"));
		holds("x", "calls=\"3\"", "C::inc", counter().add("inc", "@x(calls=\"3\")"));
		holds("x", "fair=\"weak\"", "C::inc", counter().add("inc", "@x(fair=\"weak\")"));
		empty("C::done", counter().put("done", "@tla()"));
		empty("M", counter().put("model", "@tla()"));
		empty("C::n", counter().put("attribute", "@tla()"));
		empty("C::inc::small", counter().put("pre", "@tla()"));
		empty("C::ok", counter().put("invariant", "@tla()"));
	}

	static {
		misspelled(counter(), "done", "proprety", "eventually", "property");
		misspelled(counter(), "done", "propert", "always", "property");
		misspelled(counter(), "done", "propirty", "always", "property");
		misspelled(counter(), "done", "PROPERTY", "always", "property");
		misspelled(counter(), "done", "leadTo", "done", "leadsTo");
		misspelled(counter(), "inc", "stpe", "call", "step");
		misspelled(counter(), "inc", "cals", "2", "calls");
		misspelled(counter().incTakesX(), "inc", "parm_x", "0..1", "param_x");
		misspelled(counter().incTakesX(), "inc", "paramx", "0..1", "param_x");
		misspelled(counter(), "class", "object", "2", "objects");
		misspelled(counter(), "model", "domian_Integer", "0..3", "domain_Integer");
		misspelled(counter(), "model", "domainInteger", "0..3", "domain_Integer");
		misspelled(counter(), "invariant", "a", "quiescent", "at");
		misspelled(counter(), "invariant", "ta", "quiescent", "at");
		misspelled(counter(), "invariant", "atx", "quiescent", "at");
		// The name of the annotation does not matter.
		refuse("key", "C::done", counter().put("done", "@Monitor(proprety=\"eventually\")"),
				misspelledKey("Monitor", "proprety", "property"));

		// The source order is not the alphabetical order.
		ordered("inc", "stpe=\"call\", cals=\"2\"", "cals", "calls");
		ordered("done", "propirty=\"always\", leadTo=\"done\"", "leadTo", "leadsTo");
		// A key that comes first in the alphabet and is near no setting, or has a value its near key refuses, is not named.
		ordered("done", "name=\"x\", proprety=\"eventually\"", "proprety", "property");
		ordered("inc", "stpe=\"call\", call=\"x\"", "stpe", "step");

		// PS-1 and PS-2 come first, also when the misspelled key comes first in the alphabet.
		refuse("first", "C::done", counter().put("done", "@tal(propert=\"always\")"),
				"annotation '@tal' is close to '@tla', the one annotation that the plugin reads");
		refuse("first", "C::done", counter().put("done", "@atl(propert=\"always\", property=\"eventually\")"),
				"annotation '@atl' holds the setting property=\"eventually\", which the plugin reads in '@tla' only");
		refuse("first", "C::inc", counter().add("inc", "@x(cals=\"2\", fair=\"weak\")"),
				"annotation '@x' holds the setting fair=\"weak\", which the plugin reads in '@tla' only");

		nearMiss(counter(), "done", "proprety=\"evntually\"");
		nearMiss(counter(), "done", "properties=\"3\"");
		nearMiss(counter(), "done", "leadTo=\"speed\"");
		nearMiss(counter(), "done", "propret=\"always\"");
		nearMiss(counter(), "done", "stepp=\"call\"");
		nearMiss(counter(), "inc", "stop=\"now\"");
		nearMiss(counter(), "inc", "call=\"x\"");
		nearMiss(counter(), "inc", "pair=\"left\"");
		nearMiss(counter().incTakesX(), "inc", "prm_x=\"0..1\"");
		nearMiss(counter().incTakesX(), "inc", "param_z=\"0..1\"");
		nearMiss(counter(), "class", "object=\"lamp\"");
		nearMiss(counter(), "model", "domain_Integr=\"0..3\"");
		nearMiss(counter(), "model", "unit=\"cm\"");
		for (String key : List.of("a", "t", "as", "it", "ta", "cat")) {
			for (String value : List.of("true", "3", "home")) {
				nearMiss(counter(), "invariant", key + "=\"" + value + "\"");
			}
		}
	}

	@BeforeAll
	static void oneUseProcessRunsEveryCase() {
		List<Case> cases = new ArrayList<>();
		REFUSALS.forEach(r -> cases.add(Case.generate(r.id(), r.model())));
		ALONE.forEach((id, model) -> cases.add(Case.generate(id, model)));
		NEAR_MISSES.forEach(n -> cases.add(Case.generate(n.id(), n.model())));
		results = PluginBatch.run(Env.tempDir("annotation-name"), cases);
	}

	private static Stream<Arguments> refusals(String group) {
		return REFUSALS.stream().filter(r -> r.id().startsWith(group))
				.map(r -> Arguments.of(r.site() + " " + r.message(), r));
	}

	static Stream<Arguments> closeNames() {
		return refusals("close-");
	}

	static Stream<Arguments> heldSettings() {
		return refusals("holds-");
	}

	static Stream<Arguments> noKeys() {
		return refusals("empty-");
	}

	private static void assertRefused(Refusal r) {
		results.get(r.id()).assertRefused(NOT_READ, r.site(), r.message());
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("closeNames")
	void PS1_aNameCloseToTlaIsRefused(String label, Refusal r) {
		assertRefused(r);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("heldSettings")
	void PS2_anAnnotationOfAnyNameThatHoldsASettingIsRefused(String label, Refusal r) {
		assertRefused(r);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("noKeys")
	void PS4_aTlaAnnotationWithNoKeyIsRefused(String label, Refusal r) {
		assertRefused(r);
	}

	static Stream<String> alone() {
		return ALONE.keySet().stream().sorted();
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("alone")
	void PS1_PS2_aFarNameWithNoAcceptedSettingIsLeftAlone(String id) {
		Result r = results.get(id);
		assertEquals("generated", r.verdict().get("outcome"), r.transcript());
		assertEquals(0L, r.verdict().get("exit_status"), r.transcript());
	}

	static Stream<Arguments> misspelledKeys() {
		return refusals("key-");
	}

	static Stream<Arguments> severalKeys() {
		return refusals("order-");
	}

	static Stream<Arguments> nameAndSettingFirst() {
		return refusals("first-");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("misspelledKeys")
	void PS15_aMisspelledKeyOfASettingIsRefused(String label, Refusal r) {
		assertRefused(r);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("severalKeys")
	void PS15_ofSeveralKeysTheFirstMisspelledOneInAlphabeticalOrderIsNamed(String label, Refusal r) {
		assertRefused(r);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("nameAndSettingFirst")
	void PS15_theRulesForTheNameAndForTheSettingComeFirst(String label, Refusal r) {
		assertRefused(r);
	}

	static Stream<Arguments> nearMisses() {
		return NEAR_MISSES.stream().map(n -> Arguments.of(n.site() + " " + n.keys(), n));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("nearMisses")
	void PS15_aNearMissIsNotRefused(String label, NearMiss n) {
		Result r = results.get(n.id());
		assertEquals("generated", r.verdict().get("outcome"), r.transcript());
		assertEquals(0L, r.verdict().get("exit_status"), r.transcript());
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("nearMisses")
	void PS15_aNearMissIsListed(String label, NearMiss n) {
		Result r = results.get(n.id());
		assertEquals(List.of("@atl on " + n.site()), r.verdict().get("other_annotations"), r.transcript());
	}

	private static void assertQuietStatus4(String done) {
		var cwd = Env.tempDir("annotation-quiet");
		var model = PluginBatch.write(cwd.resolve("counter.use"), counter().put("done", done).text());
		var run = UseShell.run(cwd, Optional.of(model), true, "tla -check -tlc " + Env.tlcJar() + " out");
		assertEquals(4, run.exit(), run.transcript());
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd), run.transcript());
	}

	@Test
	void PS1_aCheckWithAMisspelledAnnotationEndsAQuietRunWith4() {
		assertQuietStatus4("@tal(property=\"eventually\")");
	}

	@Test
	void PS2_aCheckWithASettingUnderAnotherNameEndsAQuietRunWith4() {
		assertQuietStatus4("@atl(property=\"eventually\")");
	}

	@Test
	void PS15_aCheckWithAMisspelledKeyEndsAQuietRunWith4() {
		assertQuietStatus4("@atl(proprety=\"eventually\")");
	}

	@Test
	void PS4_aCheckWithAnEmptyTlaAnnotationEndsAQuietRunWith4() {
		assertQuietStatus4("@tla()");
	}
}
