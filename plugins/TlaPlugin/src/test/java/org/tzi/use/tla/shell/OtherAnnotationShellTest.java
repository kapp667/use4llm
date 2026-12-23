package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.tzi.use.tla.shell.CounterModel.counter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.shell.PluginBatch.Case;
import org.tzi.use.tla.shell.PluginBatch.Result;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.UseShell;

/**
 * Claims PS-3 and PS-14, in the real USE shell: every other annotation is left alone and listed, and a model that the
 * plugin accepted keeps its outcome.
 */
class OtherAnnotationShellTest {
	private static final String MONITOR = "@Monitor(name=\"x\", ignore=\"true\", value=\"3\")";

	private static Map<String, Result> results;

	/** The annotations other tools put in the repository's models, on each kind of element. */
	private static String foreign(boolean annotated) {
		String model = """
				@Monitor(defaultPackage="net.sf.freecol.common.model")
				@tla(init="C::start")
				model M
				@Test()
				enum Color { red, green }
				@Test(name="asasa")
				@tla(objects="1")
				class C
				attributes
				  @Test(name="asds", test="sadsad")
				  n : Integer init: 0
				operations
				  start()
				  begin
				    self.n := 0
				  end
				  @tla(step="call")
				  inc()
				  begin
				    self.n := self.n + 1
				  end
				  @Test(test="sdas")
				  pre small: self.n < 2
				  @Test(sdkjf="sdflj")
				  post grown: true
				end
				@Test()
				association Self between
				  @Test()
				  C[0..1] role before
				  C[0..1] role after
				end
				constraints
				context C
				  @Test(name="kljsdf")
				  inv ok: self.n >= 0
				""";
		return annotated ? model : model.replaceAll("@(Monitor|Test)\\([^)]*\\)", "");
	}

	@BeforeAll
	static void oneUseProcessRunsEveryCase() {
		var cwd = Env.tempDir("other-annotation");
		PluginBatch.write(cwd.resolve("expected.txt"), "");
		String check = "-check -tlc " + Env.tlcJar() + " ";
		List<Case> cases = new ArrayList<>(List.of(
				new Case("monitor", counter().add("done", MONITOR).text(), check + "-expect expected.txt monitor"),
				Case.generate("three", counter()
						.put("done", MONITOR + " @Test() @probe(property=\"speed\", step=\"2\", view=\"top\")").text()),
				Case.generate("elements", counter()
						.add("model", "@doc(x=\"1\")").add("class", "@doc(x=\"1\")").add("attribute", "@doc(x=\"1\")")
						.add("inc", "@doc(x=\"1\")").add("pre", "@doc(x=\"1\")").add("invariant", "@doc(x=\"1\")").text()),
				Case.generate("types", new TypeAndSignalModel("@Monitor(x=\"1\")", "@Monitor(x=\"1\")", "", "", "@Test()",
						"@Test()").text()),
				new Case("violated", counter().add("done", MONITOR).invariant("inv low: self.n <= 1").text(), check + "violated"),
				new Case("refused", counter().add("done", MONITOR).text(), "-check refused"),
				new Case("plain", counter().text(), check + "plain"),
				Case.generate("foreign", foreign(true)),
				Case.generate("bare", foreign(false))));
		results = PluginBatch.run(cwd, cases);
	}

	private static List<String> listed(String id) {
		Result r = results.get(id);
		Object list = r.verdict().get("other_annotations");
		assertTrue(list instanceof List<?>, "other_annotations in " + r.verdict() + "\n" + r.transcript());
		return ((List<?>) list).stream().map(String::valueOf).sorted().toList();
	}

	@Test
	void PS3_aCheckWithAnotherToolsAnnotationPasses() {
		Result r = results.get("monitor");
		assertEquals("pass", r.verdict().get("outcome"), r.transcript());
		assertEquals(0L, r.verdict().get("exit_status"), r.transcript());
		for (String id : List.of("three", "elements")) {
			assertEquals("generated", results.get(id).verdict().get("outcome"), results.get(id).transcript());
		}
	}

	@Test
	void PS3_theLineAfterTheSliceLineNamesTheAnnotation() {
		Result r = results.get("monitor");
		assertEquals(List.of("tla: slice removed=none omitted=none", "tla: other annotations @Monitor on C::done"),
				r.console().subList(0, Math.min(2, r.console().size())), r.transcript());
		assertEquals(List.of("@Monitor on C::done"), listed("monitor"));
	}

	@Test
	void PS3_eachOtherAnnotationOfAnElementIsListed() {
		assertEquals(List.of("@Monitor on C::done", "@Test on C::done", "@probe on C::done"), listed("three"));
	}

	@Test
	void PS3_anAnnotationOnAnyElementIsListed() {
		assertEquals(List.of("@doc on C", "@doc on C::inc", "@doc on C::inc::small", "@doc on C::n", "@doc on C::ok", "@doc on M"),
				listed("elements"));
	}

	@Test
	void PS3_anAnnotationOnADataTypeOrASignalIsListed() {
		assertEquals(List.of("@Monitor on D", "@Monitor on D::f", "@Test on S", "@Test on S::a"), listed("types"));
	}

	@Test
	void PS3_anAnnotationOnAnEnumerationAnAssociationOrAnEndIsListed() {
		List<String> list = listed("foreign");
		for (String entry : List.of("@Test on Color", "@Test on Self", "@Test on Self::before", "@Monitor on M")) {
			assertTrue(list.contains(entry), entry + " in " + list);
		}
	}

	private static List<String> keysFrom(String id, String first) {
		List<String> keys = new ArrayList<>(results.get(id).verdict().keySet());
		int at = keys.indexOf(first);
		assertTrue(at >= 0, first + " in " + keys + "\n" + results.get(id).transcript());
		return keys.subList(at, keys.size());
	}

	@Test
	void PS3_theFieldStandsAfterExpectedTranslated() {
		assertEquals(List.of("expected_translated", "other_annotations"), keysFrom("monitor", "expected_translated"));
	}

	@Test
	void PS3_theFieldStandsBeforeTheViolation() {
		assertEquals(List.of("other_annotations", "violated", "steps"), keysFrom("violated", "other_annotations"));
	}

	@Test
	void PS3_theFieldStandsBeforeTheRefusals() {
		assertEquals(List.of("other_annotations", "refusals"), keysFrom("refused", "other_annotations"));
	}

	@Test
	void PS14_theCounterModelPassesWithNoLineAndNoFieldForOtherAnnotations() {
		Result r = results.get("plain");
		assertEquals("pass", r.verdict().get("outcome"), r.transcript());
		assertFalse(r.verdict().containsKey("other_annotations"), r.verdict().toString());
		assertTrue(r.console().stream().noneMatch(l -> l.contains("annotation")), r.transcript());
	}

	@Test
	void PS14_aModelWithTheAnnotationsOfOtherToolsHasTheOutcomeItHasWithoutThem() {
		Result annotated = results.get("foreign");
		Result bare = results.get("bare");
		Map<String, Object> verdict = annotated.verdict();
		verdict.remove("other_annotations");
		assertEquals(bare.verdict(), verdict, annotated.transcript() + "\n" + bare.transcript());
		assertFalse(bare.verdict().containsKey("refusals"), bare.transcript());
	}

	private static void assertQuietPass(String model) {
		var cwd = Env.tempDir("other-quiet");
		var file = PluginBatch.write(cwd.resolve("counter.use"), model);
		var run = UseShell.run(cwd, Optional.of(file), true, "tla -check -tlc " + Env.tlcJar() + " out");
		assertEquals(0, run.exit(), run.transcript());
		assertEquals(List.of(), run.lines());
	}

	@Test
	void PS3_aQuietPassWithAnotherAnnotationPrintsNothing() {
		assertQuietPass(counter().add("done", MONITOR).text());
	}

	@Test
	void PS14_aQuietPassOfTheCounterModelPrintsNothing() {
		assertQuietPass(counter().text());
	}
}
