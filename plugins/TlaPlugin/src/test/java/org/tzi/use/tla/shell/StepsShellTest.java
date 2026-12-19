package org.tzi.use.tla.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.tzi.use.tla.harness.ChoiceJudges;
import org.tzi.use.tla.support.Env;
import org.tzi.use.tla.support.Json;
import org.tzi.use.tla.support.UseShell;

/** Claims T3, T4 and L12, and C9 to C11 of the U18a spec, through the real USE shell with the plugin jar. */
class StepsShellTest {
	@Test
	void T3_aModelWithAnOutputStatementIsASliceThatLeavesOutThatOperationAndKeepsTheSpecOfTheRest() throws IOException {
		Path cwd = Env.tempDir("t3");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/probe-soil.use")), false, "tla out");
		assertEquals(1, run.matching("tla: slice removed=").stream().filter(l -> l.contains("C::op_print(OUTPUT_STATEMENT)")).count(), run.transcript());
		assertEquals(1, run.matching("Error: tla: GENERATED_PARTIAL the spec leaves out ").stream().filter(l -> l.contains("C::op_print")).count(), run.transcript());
		assertTrue(run.matching("tla: OUTPUT_STATEMENT").isEmpty(), "the construct is no refusal of the whole model:\n" + run.transcript());
		assertEquals(3, UseShell.exitCode(Env.tempDir("t3q"), Env.model("b/probe-soil.use"), "tla out"));
		try (Stream<Path> files = Files.exists(cwd.resolve("out")) ? Files.list(cwd.resolve("out")) : Stream.<Path>empty()) {
			List<String> spec = files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".tla") || n.endsWith(".cfg")).sorted().toList();
			assertEquals(2, spec.size(), spec.toString());
			List<String> code = Files.readAllLines(cwd.resolve("out/" + spec.stream().filter(n -> n.endsWith(".tla")).findFirst().orElseThrow())).stream()
					.filter(l -> !l.startsWith("\\*")).toList();
			assertTrue(code.stream().noneMatch(l -> l.contains("op_print")), "no action for op_print outside the comment lines:\n" + String.join("\n", code));
		}
	}

	@Test
	void T4_theUndefinedAssertModelFailsTheRunWithTheAssertMessageAndExitCode14() {
		String check = "tla -check -tlc " + Env.tlcJar() + " out";
		var loud = UseShell.run(Env.tempDir("t4a"), Optional.of(Env.model("b/u3a-undef.use")), false, check);
		assertFalse(loud.matching("Counter::probe: assertion").isEmpty(), loud.transcript());
		assertEquals(14, UseShell.exitCode(Env.tempDir("t4b"), Env.model("b/u3a-undef.use"), check));
	}

	@Test
	void L12_anInvariantLoadedByConstraintsLoadIsCheckedByTheGeneratedSpec() throws IOException {
		Path cwd = Env.tempDir("l12");
		Path loaded = cwd.resolve("extra.inv");
		Files.writeString(loaded, "context Counter inv loadedBound: self.n <= 3\n");
		var run = UseShell.run(cwd, Optional.of(Env.model("b/u3a-assert-holds.use")), false, "constraints -load " + loaded, "tla out");
		assertEquals(List.of("tla: slice removed=none omitted=none"), run.matching("tla: "), run.transcript());
		String cfg = Files.readString(cwd.resolve("out/AssertU3a.cfg"));
		assertTrue(cfg.contains("INVARIANT loadedBound"), cfg);
	}

	// U18a: a settings step with a Boolean parameter.

	private static final String CHECK = "tla -check -tlc " + Env.tlcJar() + " out";
	private static final Pattern EDGE = Pattern.compile("^\\s*-?\\d+ -> -?\\d+ \\[label=\"([^\"]*)\".*$");

	private static Path stage(String model) throws IOException {
		return Files.writeString(Env.tempDir("u18a").resolve(model), Env.resource("models/" + model));
	}

	/** The shell reads every step of the model: the slice line names nothing removed. */
	private static void assertNothingRemoved(UseShell.Run run) {
		assertEquals(List.of("tla: slice removed=none omitted=none"), run.matching("tla: slice "), run.transcript());
	}

	@Test
	void C9_everyEdgeOfTlcsGraphIsLabelledWithTheStepAndItsArguments() throws IOException {
		Path model = stage("u18a-bool-int.use");
		Path cwd = model.getParent();
		assertNothingRemoved(UseShell.run(cwd, Optional.of(model), false, "tla out"));
		Path dir = cwd.resolve("out");
		Path dot = dir.resolve("graph.dot");
		ChoiceJudges.tlc(dir, "BoolParam", "-dump", "dot,actionlabels", dot.toString());
		Map<String, Integer> labels = new TreeMap<>();
		for (String line : Files.readAllLines(dot)) {
			Matcher m = EDGE.matcher(line);
			if (m.matches()) {
				labels.merge(m.group(1), 1, Integer::sum);
			}
		}
		assertEquals(Map.of("Lamp_new", 1, "Lamp_set(Lamp_1,FALSE,1)", 3, "Lamp_set(Lamp_1,TRUE,1)", 3), labels);
	}

	@Test
	void C10_aBooleanParameterStepRunsUnderTheShellAndExploresSixStates() throws IOException {
		for (String name : List.of("u18a-bool-only.use", "u18a-bool-int.use")) {
			Path model = stage(name);
			Path cwd = model.getParent();
			assertNothingRemoved(UseShell.run(cwd, Optional.of(model), false, CHECK));
			assertEquals(0, UseShell.exitCode(cwd, model, CHECK), name);
			Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
			assertEquals("pass", verdict.get("outcome"), name);
			assertEquals(6L, verdict.get("distinct_states"), name);
			assertEquals(1L, verdict.get("initial_states"), name);
			assertEquals(List.of(), verdict.get("never_enabled"), name);
		}
	}

	@Test
	void C11_weakFairnessOnAStepWithAParameterNamesTheStepsNextDisjunct() throws IOException {
		Path model = stage("u18a-bool-fair.use");
		Path cwd = model.getParent();
		assertNothingRemoved(UseShell.run(cwd, Optional.of(model), false, CHECK));
		assertEquals(0, UseShell.exitCode(cwd, model, CHECK));
		String spec = Files.readString(cwd.resolve("out/BoolParam.tla"));
		String expected = "Spec == Init /\\ [][Next]_vars /\\ WF_vars((\\E self \\in {Lamp_Pool[i] : i \\in 1..Len(Lamp_Pool)} : \\E p__b \\in {FALSE, TRUE} : Lamp_set(self, p__b)))";
		assertTrue(spec.lines().anyMatch(expected::equals), spec);
		assertEquals("pass", Json.object(Files.readString(cwd.resolve("out/tla-verdict.json"))).get("outcome"));
	}
}
