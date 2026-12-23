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
 * Claims PS-11 and PS-13, in the real USE shell: a refusal shows a setting as the model writes it, and a removed element
 * carries its reason.
 */
class RefusalTextShellTest {
	private static Map<String, Result> results;

	/** An account whose balance is a Real. The property funded reads the balance, which the plugin leaves out. */
	private static String account(String property) {
		return """
				model Bank

				@tla(objects="1", step="new")
				class Account
				attributes
				  balance : Real init: 0.0
				operations
				  @tla(property="%s")
				  funded() : Boolean = self.balance >= 10.0

				  @tla(step="call")
				  deposit()
				  begin
				    self.balance := self.balance + 10.0
				  end
				  pre belowLimit: self.balance < 50.0
				end
				""".formatted(property);
	}

	/** The counter with a Real attribute r, and a query poor that reads it. */
	private static CounterModel poor() {
		return counter().attributes("r : Real init: 0.0").operations("poor() : Boolean = self.r >= 1.0");
	}

	/** A reduction of the model by poor. The invariant calls poor, so the plugin translates the query and removes it. */
	private static String reduced(String key) {
		return poor().put("model", "@tla(init=\"C::start\", " + key + "=\"C::poor\")").invariant("inv uses: self.poor()").text();
	}

	private static String removals() {
		return counter()
				.attributes("r : Real init: 0.0")
				.attributes("o : OrderedSet(Integer)")
				.invariant("inv reads: self.r = self.r")
				.text()
				.replace("model M\n", "model M\ndataType Unused\nend\n");
	}

	@BeforeAll
	static void oneUseProcessRunsEveryCase() {
		List<Case> cases = new ArrayList<>(List.of(
				Case.generate("eventually", account("eventually")),
				Case.generate("always", account("always")),
				Case.generate("often", account("infinitelyOften")),
				Case.generate("leads", poor().put("done", "@tla(leadsTo=\"poor\")").text()),
				Case.generate("view", reduced("view")),
				Case.generate("constraint", reduced("actionConstraint")),
				new Case("removals", removals(), "-check -tlc " + Env.tlcJar() + " removals")));
		results = PluginBatch.run(Env.tempDir("refusal-text"), cases);
	}

	private static void assertReadsRemoved(String id, String site, String setting) {
		results.get(id).assertRefused("SETTING_READS_REMOVED", site, "@tla setting " + setting + " reads " + site + ", which the slice removed");
	}

	@ParameterizedTest
	@CsvSource({ "eventually,eventually", "always,always", "often,infinitelyOften" })
	void PS11_aPropertyIsShownAsTheModelWritesIt(String id, String value) {
		assertReadsRemoved(id, "Account::funded", "property=\"" + value + "\" on Account::funded");
	}

	@Test
	void PS11_aLeadsToIsShownAsTheModelWritesIt() {
		assertReadsRemoved("leads", "C::poor", "leadsTo=\"poor\" on C::done");
	}

	@ParameterizedTest
	@CsvSource({ "view,view", "constraint,actionConstraint" })
	void PS11_aReductionIsShownAsTheModelWritesIt(String id, String key) {
		assertReadsRemoved(id, "C::poor", key + "=\"C::poor\"");
	}

	private static Map<?, ?> entry(String element) {
		Result r = results.get("removals");
		return ((List<?>) r.verdict().get("slice")).stream().map(e -> (Map<?, ?>) e).filter(e -> element.equals(e.get("element")))
				.findFirst().orElseThrow(() -> new AssertionError("no " + element + " in " + r.verdict() + "\n" + r.transcript()));
	}

	/** The entry as the file writes it: its keys in order, with their values. */
	private static String written(String element) {
		return entry(element).entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList().toString();
	}

	@Test
	void PS13_anElementRemovedByACodeCarriesTheReason() {
		assertEquals("[kind=attribute, element=C::r, status=removed, code=REAL_TYPE, message=type Real of C::r is not supported.]",
				written("C::r"));
		assertEquals("[kind=attribute, element=C::o, status=removed, code=UNKNOWN_TYPE, "
				+ "message=type OrderedSet(Integer) of C::o is not supported.]", written("C::o"));
		assertEquals("partial_pass", results.get("removals").verdict().get("outcome"), results.get("removals").transcript());
	}

	@Test
	void PS13_anElementRemovedThroughAnotherKeepsDependsAlone() {
		assertEquals("[kind=invariant, element=C::reads, status=removed, depends=C::r]", written("C::reads"));
	}

	@Test
	void PS13_anElementThatIsNotRemovedCarriesNoReason() {
		assertEquals("[kind=attribute, element=C::n, status=translated]", written("C::n"));
		assertEquals("[kind=type, element=Unused, status=omitted, reason=dead_declaration]", written("Unused"));
	}

	private static void assertQuietStatus(String model, int status) {
		var cwd = Env.tempDir("refusal-quiet");
		var file = PluginBatch.write(cwd.resolve("model.use"), model);
		var run = UseShell.run(cwd, Optional.of(file), true, "tla -check -tlc " + Env.tlcJar() + " out");
		assertEquals(status, run.exit(), run.transcript());
	}

	@Test
	void PS11_theRefusalEndsAQuietRunWith4() {
		assertQuietStatus(account("eventually"), 4);
	}

	@Test
	void PS13_aRunWithARemovedElementEndsAQuietRunWith3() {
		assertQuietStatus(removals(), 3);
	}
}
