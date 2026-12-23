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
 * Claims PS-1, PS-2 and PS-4, in the real USE shell: an annotation whose name is close to tla, one that holds a setting
 * of the plugin, and a tla annotation with no key are refused. Every other annotation is left alone.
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

	private static Map<String, Result> results;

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

	@BeforeAll
	static void oneUseProcessRunsEveryCase() {
		List<Case> cases = new ArrayList<>();
		REFUSALS.forEach(r -> cases.add(Case.generate(r.id(), r.model())));
		ALONE.forEach((id, model) -> cases.add(Case.generate(id, model)));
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
	void PS4_aCheckWithAnEmptyTlaAnnotationEndsAQuietRunWith4() {
		assertQuietStatus4("@tla()");
	}
}
