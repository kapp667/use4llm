package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.tzi.use.tla.shell.CounterModel.counter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.tzi.use.tla.shell.PluginBatch.Case;
import org.tzi.use.tla.shell.PluginBatch.Result;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims PS-5 and PS-6, in the real USE shell: a setting on a data type, a signal or one of their members is refused,
 * and init names an operation with a body.
 */
class SettingPlaceShellTest {
	private static final String ON_TYPE = "@tla key 'property' is not allowed on a data type or its members; it belongs on a query";
	private static final String ON_SIGNAL = "@tla key 'step' is not allowed on a signal or its attributes; it belongs on a class or an operation without result";
	private static final String PROPERTY = "@tla(property=\"eventually\")";
	private static final String STEP = "@tla(step=\"call\")";

	private static Map<String, Result> results;

	private static Case typed(String id, TypeAndSignalModel model) {
		return Case.generate(id, model.text());
	}

	private static CounterModel init(String name) {
		return counter().put("model", "@tla(init=\"" + name + "\")");
	}

	@BeforeAll
	static void oneUseProcessRunsEveryCase() {
		List<Case> cases = new ArrayList<>(List.of(
				typed("type", TypeAndSignalModel.onType(PROPERTY)),
				typed("query", TypeAndSignalModel.onQuery(PROPERTY)),
				typed("pre", TypeAndSignalModel.onPre(PROPERTY)),
				typed("post", TypeAndSignalModel.onPost(PROPERTY)),
				typed("signal", TypeAndSignalModel.onSignal(STEP)),
				typed("signal-attribute", TypeAndSignalModel.onSignalAttribute(STEP)),
				typed("close-query", TypeAndSignalModel.onQuery("@tal(property=\"eventually\")")),
				typed("close-signal-attribute", TypeAndSignalModel.onSignalAttribute("@TLA(x=\"1\")")),
				typed("empty-type", TypeAndSignalModel.onType("@tla()")),
				typed("empty-signal-attribute", TypeAndSignalModel.onSignalAttribute("@tla()")),
				typed("unannotated", TypeAndSignalModel.plain()),
				Case.generate("init-query", init("C::done").text()),
				Case.generate("init-no-body", init("C::empty").operations("empty()").text()),
				Case.generate("init-body", init("C::start").text())));
		results = PluginBatch.run(Env.tempDir("setting-place"), cases);
	}

	@ParameterizedTest
	@CsvSource({ "type,D", "query,D::f", "pre,D::f::p", "post,D::f::q" })
	void PS5_aSettingOnADataTypeOrAMemberOfItIsRefused(String id, String site) {
		results.get(id).assertRefused("SETTING_WRONG_ELEMENT", site, ON_TYPE);
	}

	@ParameterizedTest
	@CsvSource({ "signal,S", "signal-attribute,S::a" })
	void PS5_aSettingOnASignalOrItsAttributeIsRefused(String id, String site) {
		results.get(id).assertRefused("SETTING_WRONG_ELEMENT", site, ON_SIGNAL);
	}

	@ParameterizedTest
	@CsvSource({ "close-query,D::f,tal", "close-signal-attribute,S::a,TLA" })
	void PS5_aNameCloseToTlaIsRefusedThereToo(String id, String site, String name) {
		results.get(id).assertRefused("SETTING_NOT_READ", site,
				"annotation '@" + name + "' is close to '@tla', the one annotation that the plugin reads");
	}

	@ParameterizedTest
	@CsvSource({ "empty-type,D", "empty-signal-attribute,S::a" })
	void PS5_anEmptyTlaAnnotationIsRefusedThereToo(String id, String site) {
		results.get(id).assertRefused("SETTING_NOT_READ", site, "annotation '@tla' holds no setting");
	}

	@Test
	void PS5_aDataTypeAndASignalWithNoAnnotationAreStillDeadDeclarations() {
		Result r = results.get("unannotated");
		assertEquals("generated_partial", r.verdict().get("outcome"), r.transcript());
		assertEquals(3L, r.verdict().get("exit_status"), r.transcript());
	}

	@ParameterizedTest
	@CsvSource({ "init-query,C::done", "init-no-body,C::empty" })
	void PS6_initNamingAnOperationWithNoBodyIsRefused(String id, String name) {
		results.get(id).assertRefused("SETTING_UNRESOLVED", "M",
				"@tla key 'init' names '" + name + "', which is not an operation with a body of the model");
	}

	@Test
	void PS6_initNamingAnOperationWithABodyIsRead() {
		Result r = results.get("init-body");
		assertEquals("generated", r.verdict().get("outcome"), r.transcript());
	}

	@Test
	void PS6_aCheckWithInitNamingAQueryEndsAQuietRunWith4() {
		var cwd = Env.tempDir("init-quiet");
		var model = PluginBatch.write(cwd.resolve("counter.use"), init("C::done").text());
		var run = UseShell.run(cwd, Optional.of(model), true, "tla -check -tlc " + Env.tlcJar() + " out");
		assertEquals(4, run.exit(), run.transcript());
		assertEquals(List.of("tla-verdict.json"), UseShell.outFiles(cwd), run.transcript());
	}
}
