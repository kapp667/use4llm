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

/** Claims T3, T4 and L12, C9 to C11 of the U18a spec, and C9' to C11', C15 to C17 of its round 2, through the real USE shell with the plugin jar. */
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
		assertEquals(Map.of("Lamp_new", 1, "Lamp_set(Lamp_1,FALSE,1)", 4, "Lamp_set(Lamp_1,TRUE,1)", 4, "Lamp_set(Lamp_1,Undef,1)", 4), labels);
	}

	@Test
	void C10_aBooleanParameterStepRunsUnderTheShellAndExploresEightStates() throws IOException {
		for (String name : List.of("u18a-bool-only.use", "u18a-bool-int.use")) {
			Path model = stage(name);
			Path cwd = model.getParent();
			assertNothingRemoved(UseShell.run(cwd, Optional.of(model), false, CHECK));
			assertEquals(0, UseShell.exitCode(cwd, model, CHECK), name);
			Map<String, Object> verdict = Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
			assertEquals("pass", verdict.get("outcome"), name);
			assertEquals(8L, verdict.get("distinct_states"), name);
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
		String expected = "Spec == Init /\\ [][Next]_vars /\\ WF_vars((\\E self \\in {Lamp_Pool[i] : i \\in 1..Len(Lamp_Pool)} : \\E p__b \\in {FALSE, TRUE, Undef} : Lamp_set(self, p__b)))";
		assertTrue(spec.lines().anyMatch(expected::equals), spec);
		assertEquals("pass", Json.object(Files.readString(cwd.resolve("out/tla-verdict.json"))).get("outcome"));
	}

	// U18a, round 2: the order of the arguments, and the undefined Boolean argument.

	private static final Pattern NODE = Pattern.compile("^\\s*(-?\\d+) \\[label=\"((?:[^\"\\\\]|\\\\.)*)\".*$");
	private static final Pattern ARROW = Pattern.compile("^\\s*(-?\\d+) -> (-?\\d+) \\[label=\"([^\"]*)\".*$");

	/** TLC's labelled graph of a spec that the shell wrote under {@code out}: the text of each state, and each edge as from, to and label. */
	private record Graph(Map<String, String> states, List<String[]> edges) {
		/** The text of the state that the edge with this label leads to, from the state after the step named {@code first}. */
		List<String> targets(String first, String label) {
			List<String> starts = edges.stream().filter(e -> e[2].equals(first)).map(e -> e[1]).toList();
			return edges.stream().filter(e -> starts.contains(e[0]) && e[2].equals(label)).map(e -> states.get(e[1]).replace("\\n", "\n")).toList();
		}

		List<String> labels(String prefix) {
			return edges.stream().map(e -> e[2]).filter(l -> l.startsWith(prefix)).sorted().toList();
		}
	}

	private static Graph graph(Path cwd, String module) throws IOException {
		Path dir = cwd.resolve("out");
		Path dot = dir.resolve("graph.dot");
		ChoiceJudges.tlc(dir, module, "-dump", "dot,actionlabels", dot.toString());
		Map<String, String> states = new TreeMap<>();
		List<String[]> edges = new java.util.ArrayList<>();
		for (String line : Files.readAllLines(dot)) {
			Matcher edge = ARROW.matcher(line);
			Matcher node = NODE.matcher(line);
			if (edge.matches()) {
				edges.add(new String[] {edge.group(1), edge.group(2), edge.group(3)});
			} else if (node.matches()) {
				states.put(node.group(1), node.group(2));
			}
		}
		return new Graph(states, edges);
	}

	/** The value of one variable in each state text. */
	private static List<String> values(List<String> states, String variable) {
		return states.stream().flatMap(t -> t.lines().filter(l -> l.contains(variable + " = ")).map(l -> l.substring(l.indexOf(" = ") + 3))).toList();
	}

	private static Map<String, Object> checked(Path model, int exit) throws IOException {
		Path cwd = model.getParent();
		assertNothingRemoved(UseShell.run(cwd, Optional.of(model), false, CHECK));
		assertEquals(exit, UseShell.exitCode(cwd, model, CHECK), model.getFileName().toString());
		return Json.object(Files.readString(cwd.resolve("out/tla-verdict.json")));
	}

	@Test
	void C16_theArgumentsOfTlcsLabelsAreInTheOrderOfTheDeclarationAndMeanWhatUseDoes() throws IOException {
		Path model = stage("u18a-order.use");
		Map<String, Object> verdict = checked(model, 0);
		Graph graph = graph(model.getParent(), "Q");
		// put(true, false) in USE sets on to the first argument: ?Lamp_1.on is true.
		List<String> after = graph.targets("Lamp_new", "Lamp_put(Lamp_1,TRUE,FALSE)");
		assertEquals(1, after.size(), after.toString());
		assertTrue(after.get(0).contains("Lamp_on = (Lamp_1 :> TRUE)"), after.get(0));
		List<String> other = graph.targets("Lamp_new", "Lamp_put(Lamp_1,FALSE,TRUE)");
		assertEquals(1, other.size(), other.toString());
		assertTrue(other.get(0).contains("Lamp_on = (Lamp_1 :> FALSE)"), other.get(0));
		List<String> values = List.of("FALSE", "TRUE", "Undef");
		List<String> expected = values.stream().flatMap(x -> values.stream().map(a -> "Lamp_put(Lamp_1," + x + "," + a + ")")).sorted().toList();
		assertEquals(expected, graph.labels("Lamp_put("));
		assertEquals("pass", verdict.get("outcome"));
		assertEquals(5L, verdict.get("distinct_states"));
		assertEquals(List.of(), verdict.get("never_enabled"));
	}

	@Test
	void C17_anUndefinedBooleanArgumentThatUseAcceptsViolatesTheInvariantItBreaks() throws IOException {
		Path model = stage("u18a-undef.use");
		Map<String, Object> verdict = checked(model, 12);
		assertEquals("invariant_violated", verdict.get("outcome"));
		String spec = Files.readString(model.getParent().resolve("out/U.tla"));
		assertTrue(spec.contains("(p__x \\in {FALSE, TRUE, Undef})"), spec);
	}

	@Test
	void C15_aBodyThatReadsTheUndefinedArgumentEndsInTheStateUseReachesWithNull() throws IOException {
		Path model = stage("u18a-undef-read.use");
		Map<String, Object> verdict = checked(model, 0);
		Graph graph = graph(model.getParent(), "UndefRead");
		// USE: put(null) gives null, put(true) gives n = 1 and put(false) gives n = 2.
		assertEquals(List.of("(Lamp_1 :> Undef)"), values(graph.targets("Lamp_new", "Lamp_put(Lamp_1,Undef)"), "Lamp_n"));
		assertEquals(List.of("(Lamp_1 :> 1)"), values(graph.targets("Lamp_new", "Lamp_put(Lamp_1,TRUE)"), "Lamp_n"));
		assertEquals(List.of("(Lamp_1 :> 2)"), values(graph.targets("Lamp_new", "Lamp_put(Lamp_1,FALSE)"), "Lamp_n"));
		assertEquals("pass", verdict.get("outcome"));
		assertEquals(5L, verdict.get("distinct_states"));
	}
}
